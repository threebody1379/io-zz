package io.zz.ecs.pay.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.service.PayRefundQueryService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOption;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 支付退款单查询接口（只读）。
 * <p>
 * 退款单体不对外提供修改入口：发起退款走 {@code /pay/order/process}（action=REFUND，只建单），
 * 建单后由退款单事件自动执行出款（失败可用 action=REFUND_EXECUTE 手工重试），
 * 退款通知由渠道回调驱动。
 */
@RestController
@RequestMapping("/pay/refund")
@RequiredArgsConstructor
public class PayRefundController {
    private final PayRefundQueryService payRefundQueryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(PayRefund.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(PayRefund.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<PayRefundQueryService.PayRefundDTO> page(@RequestBody PayRefundQueryService.PageReq req) {
        return payRefundQueryService.page(req);
    }

    @PostMapping("/list")
    public List<PayRefundQueryService.PayRefundDTO> list(@RequestBody PayRefundQueryService.ListReq req) {
        return payRefundQueryService.list(req);
    }

    @PostMapping("/detail")
    public PayRefundQueryService.PayRefundDTO detail(@RequestBody PayRefundQueryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return payRefundQueryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody PayRefundQueryService.StatReq req) {
        return payRefundQueryService.stat(req);
    }
}
