package io.zz.ecs.order.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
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
 * 售后中心接口：查询走标准 page / list / detail / stat，写操作统一走 {@code /process} 按 {@code action} 分发。
 * <p>
 * 售后单承载取消订单 / 仅退款 / 退货退款 / 换货四类逆向交易；
 * 建单（APPLY）与状态流转（审核 / 寄回 / 退款 / 换货发货）均由动作处理器推进，不再提供 upsert 写入口。
 */
@RestController
@RequestMapping("/order/after-sale")
@RequiredArgsConstructor
public class OrderAfterSaleController {
    /** 处理动作的分布式锁场景，最终 key 形如 {@code 服务名:环境:support:lock:after-sale:process:id:1} */
    private static final String LOCK_SCENE = "after-sale:process";

    private final OrderAfterSaleService afterSaleService;
    private final DistributedLock distributedLock;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(OrderAfterSale.Type.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(OrderAfterSale.Status.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> reasonTypes = Arrays.stream(OrderAfterSale.ReasonType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> features = Arrays.stream(OrderAfterSale.Feature.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> actions = Arrays.stream(OrderAfterSaleProcessor.Action.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("types", types, "statuses", statuses,
                "reasonTypes", reasonTypes, "features", features, "actions", actions);
    }

    @PostMapping("/page")
    public IPage<OrderAfterSaleService.AfterSaleDTO> page(@RequestBody OrderAfterSaleService.PageReq req) {
        return afterSaleService.page(req);
    }

    @PostMapping("/list")
    public List<OrderAfterSaleService.AfterSaleDTO> list(@RequestBody OrderAfterSaleService.ListReq req) {
        return afterSaleService.list(req);
    }

    @PostMapping("/detail")
    public OrderAfterSaleService.AfterSaleDTO detail(@RequestBody OrderAfterSaleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedItems(true);
        return afterSaleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /**
     * 统一动作入口：售后单的审核 / 寄回 / 退款 / 换货发货等动作都从这里按 {@code action} 分发
     * （{@link OrderAfterSaleProcessor.Action}）。
     * <p>
     * 请求体即动作参数，例如
     * {@code {"action":"APPLY","orderId":1,"type":"REFUND","memberId":1,"items":[{"orderItemId":1,"skuId":1,"quantity":1,"refundAmount":10}]}}，
     * 推进状态则用 {@code {"action":"APPROVE","id":1,"auditRemark":"同意"}}。
     * APPLY 只允许建单，状态一律由 APPROVE / REJECT / WAITING_RETURN / RETURN / RETURNED /
     * REFUND / EXCHANGE_SEND / CLOSE 等动作按类型与状态准入推进，不接受直改 status。
     * 各处理器只解析自己需要的字段，未识别字段忽略。
     * <p>
     * 整个分发过程持有分布式锁：优先按售后单（{@code id} → {@code afterSaleNo}）加锁，
     * 无法定位售后单时（如建单）退化为按操作人加锁，避免并发重复建单。
     */
    @PostMapping("/process")
    public OrderAfterSaleProcessor.ProcessResult process(@RequestBody Map<String, Object> params,
                                                        WebOperator operator) {
        Object actionValue = params.get("action");
        Zssert.checkNonNull(actionValue, "处理动作不能为空");

        OrderAfterSaleProcessor.Action action;
        try {
            action = OrderAfterSaleProcessor.Action.valueOf(String.valueOf(actionValue));
        } catch (IllegalArgumentException e) {
            throw ResultCode.INVALID_PARAMS.toException("不支持的处理动作: " + actionValue);
        }

        Long id = Optional.ofNullable(params.get("id"))
                .map(String::valueOf).map(Long::valueOf).orElse(null);
        String afterSaleNo = Optional.ofNullable(params.get("afterSaleNo"))
                .map(String::valueOf).filter(StringUtils::hasText).orElse(null);

        return distributedLock.execute(LOCK_SCENE, lockBizKey(id, afterSaleNo, operator), () -> {
            OrderAfterSaleProcessor.ProcessResult result = afterSaleService.process(
                    OrderAfterSaleService.ProcessReq.builder()
                            .action(action)
                            .id(id)
                            .afterSaleNo(afterSaleNo)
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
     * 锁粒度：有 {@code id} 锁售后单、否则用 {@code afterSaleNo}，都没有时退化为操作人维度。
     * <p>
     * 建单没有售后单标识，必须按操作人加锁：否则同一用户的并发建单会同时通过 Service 内的幂等判定。
     */
    private String lockBizKey(Long id, String afterSaleNo, WebOperator operator) {
        if (id != null) {
            return "id:" + id;
        }
        if (StringUtils.hasText(afterSaleNo)) {
            return "afterSaleNo:" + afterSaleNo;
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
    public List<Map<String, Object>> stat(@RequestBody OrderAfterSaleService.StatReq req) {
        return afterSaleService.stat(req);
    }

}
