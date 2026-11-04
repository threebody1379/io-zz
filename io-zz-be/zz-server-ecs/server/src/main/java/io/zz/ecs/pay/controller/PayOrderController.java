package io.zz.ecs.pay.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.enums.Currency;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.redis.lock.DistributedLock;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 支付订单管理端接口。
 * <p>
 * 写操作只有 {@code /process} 一个入口：请求体里的 {@code action} 决定动作
 * （{@link PayOrderProcessor.Action}），动作自己的参数与 action 平铺在同一个请求体里，由各处理器自行解析：
 * 建单 / 下单 / 付款码 / 查单 / 撤销 / 关单 / 发起退款 / 执行退款。
 */
@RestController
@RequestMapping("/pay/order")
@RequiredArgsConstructor
public class PayOrderController {
    /** 处理动作的分布式锁场景，最终 key 形如 {@code 服务名:环境:support:lock:pay-order:process:id:1} */
    private static final String LOCK_SCENE = "pay-order:process";

    private final PayOrderService payOrderService;
    private final PayOrderQueryService payOrderQueryService;
    private final DistributedLock distributedLock;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(PayOrder.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(PayOrder.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> currencies = Arrays.stream(Currency.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> tradeScenes = Arrays.stream(PayOrder.TradeScene.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> payScenes = Arrays.stream(PayChannel.Scene.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses,
                "features", features,
                "currencies", currencies,
                "tradeScenes", tradeScenes,
                "payScenes", payScenes);
    }

    @PostMapping("/page")
    public IPage<PayOrderQueryService.PayOrderDTO> page(@RequestBody PayOrderQueryService.PageReq req) {
        return payOrderQueryService.page(req);
    }

    @PostMapping("/list")
    public List<PayOrderQueryService.PayOrderDTO> list(@RequestBody PayOrderQueryService.ListReq req) {
        return payOrderQueryService.list(req);
    }

    @PostMapping("/detail")
    public PayOrderQueryService.PayOrderDTO detail(@RequestBody PayOrderQueryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return payOrderQueryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /**
     * 统一动作入口：建单与所有资金 / 状态动作都从这里按 {@code action} 分发。
     * <p>
     * 请求体即动作参数，例如
     * {@code {"action":"CREATE","bizType":"ORDER","bizNo":"B1","channelCode":"mock-native","amount":10.00}}、
     * {@code {"action":"PREPAY","id":1,"openId":"oX","clientIp":"1.2.3.4"}}、
     * {@code {"action":"REFUND","id":1,"refundAmount":10.00,"reason":"用户申请"}}、
     * {@code {"action":"REFUND_EXECUTE","refundNo":"REF..."}}。
     * 各处理器只解析自己需要的字段，未识别字段忽略。
     * <p>
     * 整个分发过程持有分布式锁：优先按单据（{@code id} → {@code payNo}）加锁，
     * 无法定位单据时（如建单）退化为按操作人加锁，避免重复提交导致状态 / 资金被重复变更。
     */
    @PostMapping("/process")
    public PayOrderProcessor.ProcessResult process(@RequestBody Map<String, Object> params, WebOperator operator) {
        Object actionValue = params.get("action");
        Zssert.checkNonNull(actionValue, "处理动作不能为空");

        PayOrderProcessor.Action action;
        try {
            action = PayOrderProcessor.Action.valueOf(String.valueOf(actionValue));
        } catch (IllegalArgumentException e) {
            throw ResultCode.INVALID_PARAMS.toException("不支持的处理动作: " + actionValue);
        }

        Long id = Optional.ofNullable(params.get("id"))
                .map(String::valueOf).map(Long::valueOf).orElse(null);
        String payNo = Optional.ofNullable(params.get("payNo"))
                .map(String::valueOf).filter(StringUtils::hasText).orElse(null);

        String bizType = Optional.ofNullable(params.get("bizType"))
                .map(String::valueOf).filter(StringUtils::hasText).orElse(null);
        String bizNo = Optional.ofNullable(params.get("bizNo"))
                .map(String::valueOf).filter(StringUtils::hasText).orElse(null);

        return distributedLock.execute(LOCK_SCENE, lockBizKey(id, payNo, bizType, bizNo, operator), () -> {
            PayOrderProcessor.ProcessResult result = payOrderService.process(PayOrderService.ProcessReq.builder()
                    .action(action)
                    .id(id)
                    .payNo(payNo)
                    .params(params)
                    .operator(operator)
                    .build());
            // 处理器用异常表达失败，success=false 是保留给「业务失败但不算异常」的场景
            if (!Boolean.TRUE.equals(result.getSuccess())) {
                throw ResultCode.INVALID_PARAMS.toException(result.getMsg());
            }
            return result;
        });
    }

    /**
     * 锁粒度：有 {@code id} 锁单据、否则用 {@code payNo}，都没有时用 {@code bizType:bizNo}，
     * 最后退化为操作人维度。
     * <p>
     * 建单（CREATE）没有 id / payNo，必须按业务单据加锁：否则同一业务单的并发建单
     * 会同时通过 Service 内的幂等判定，开出两张支付单。
     */
    private String lockBizKey(Long id, String payNo, String bizType, String bizNo, WebOperator operator) {
        if (id != null) {
            return "id:" + id;
        }
        if (StringUtils.hasText(payNo)) {
            return "payNo:" + payNo;
        }
        if (StringUtils.hasText(bizType) && StringUtils.hasText(bizNo)) {
            return "biz:" + bizType + ":" + bizNo;
        }
        String operatorKey = Optional.ofNullable(operator)
                .map(WebOperator::getOperatorId)
                .map(String::valueOf)
                .or(() -> Optional.ofNullable(operator)
                        .map(WebOperator::getOperatorName)
                        .filter(StringUtils::hasText))
                .orElse("anonymous");
        return "operator:" + operatorKey;
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody PayOrderQueryService.StatReq req) {
        return payOrderQueryService.stat(req);
    }

}
