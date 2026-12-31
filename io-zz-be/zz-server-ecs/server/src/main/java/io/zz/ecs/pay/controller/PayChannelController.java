package io.zz.ecs.pay.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.ConfigFieldUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 支付渠道配置管理端接口。
 */
@RestController
@RequestMapping("/pay/channel")
@RequiredArgsConstructor
public class PayChannelController {
    private final PayChannelService payChannelService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        // types[].ext 带参数类与字段元数据，前端按渠道类型动态渲染参数表单
        List<WebOption> types = Arrays.stream(PayChannel.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of(
                                "configClass", e.getConfigClass().getSimpleName(),
                                "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                        .build())
                .toList();
        List<WebOption> scenes = Arrays.stream(PayChannel.Scene.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(PayChannel.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("types", types, "scenes", scenes, "statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<PayChannelService.PayChannelDTO> page(@RequestBody PayChannelService.PageReq req) {
        return payChannelService.page(req);
    }

    @PostMapping("/list")
    public List<PayChannelService.PayChannelDTO> list(@RequestBody PayChannelService.ListReq req) {
        return payChannelService.list(req);
    }

    @PostMapping("/detail")
    public PayChannelService.PayChannelDTO detail(@RequestBody PayChannelService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return payChannelService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public PayChannelService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return payChannelService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        PayChannel.Type type;
        PayChannel.Scene scene;
        /** 绑定的收银终端号：一条渠道配置对应一台终端，由 scene 决定主扫 / 被扫 */
        String terminalNo;
        String description;
        Map<String, Object> config;
        EnableEnum status;
        Integer priority;
        Set<PayChannel.Feature> enabledFeatures;
        Set<PayChannel.Feature> disabledFeatures;

        public PayChannelService.UpsertReq toReq(WebOperator operator) {
            return PayChannelService.UpsertReq.builder()
                    .channel(PayChannel.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .scene(scene)
                            .terminalNo(terminalNo)
                            .description(description)
                            .config(config)
                            .status(status)
                            .priority(priority)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新支付渠道")
                    .operator(operator)
                    .build();
        }
    }
}
