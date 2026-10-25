package io.zz.ecs.pay.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.service.PayRequestLogService;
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
 * 支付渠道请求日志查询接口。
 * <p>
 * 一张表覆盖两个方向：REQUEST（我方请求渠道：下单 / 关单 / 退款）与 CALLBACK（渠道通知我方：支付 / 退款回调）。
 * 日志只追加不修改，写入入口为 {@code PayRequestLogService#record}（由支付 / 退款动作内部调用），
 * 故本 Controller 不提供 upsert。
 */
@RestController
@RequestMapping("/pay/request-log")
@RequiredArgsConstructor
public class PayRequestLogController {
    private final PayRequestLogService payRequestLogService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        // actions[].ext 带 direction，前端按方向过滤可选动作
        List<WebOption> directions = Arrays.stream(PayRequestLog.Direction.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> actions = Arrays.stream(PayRequestLog.Action.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of("direction", e.getDirection().name()))
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(PayRequestLog.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("directions", directions, "actions", actions, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<PayRequestLogService.PayRequestLogDTO> page(@RequestBody PayRequestLogService.PageReq req) {
        return payRequestLogService.page(req);
    }

    @PostMapping("/list")
    public List<PayRequestLogService.PayRequestLogDTO> list(@RequestBody PayRequestLogService.ListReq req) {
        return payRequestLogService.list(req);
    }

    @PostMapping("/detail")
    public PayRequestLogService.PayRequestLogDTO detail(@RequestBody PayRequestLogService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return payRequestLogService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }
}
