package io.zz.infra.sms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.entity.SmsTemplate;
import io.zz.infra.sms.service.SmsMsgService;
import io.zz.infra.sms.service.SmsService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/sms/msg")
@RequiredArgsConstructor
public class SmsMsgController {
    private final SmsMsgService smsMsgService;
    private final SmsService smsService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(SmsMsg.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.name())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(SmsMsg.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<SmsMsgService.SmsMsgDTO> page(@RequestBody SmsMsgService.PageReq req) {
        return smsMsgService.page(req);
    }

    @PostMapping("/list")
    public List<SmsMsgService.SmsMsgDTO> list(@RequestBody SmsMsgService.ListReq req) {
        return smsMsgService.list(req);
    }

    @PostMapping("/detail")
    public SmsMsgService.SmsMsgDTO detail(@RequestBody SmsMsgService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return smsMsgService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SmsMsgService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return smsMsgService.upsert(req.toReq(operator));
    }

    @PostMapping("/batch-send")
    public void batchSend(@RequestBody BatchSendReq req, WebOperator operator) {
        Zssert.checkNotEmpty(req.getIds(), "短信消息ID不能为空");
        smsService.send(req.getIds());
    }

    @Data
    static class BatchSendReq {
        Set<Long> ids;
    }

    @Data
    static class UpsertReq {
        Long id;
        Long templateId;
        String templateCode;
        String mobile;
        SmsMsg.Status status;
        LocalDateTime sendTime;
        LocalDateTime reportTime;
        Map<String, Object> contentParams;
        String content;
        String bizType;
        String bizNo;
        Long batchId;
        SmsTemplate.ProviderMeta providerMeta;
        Integer failCount;

        Set<SmsMsg.Feature> enabledFeatures;
        Set<SmsMsg.Feature> disabledFeatures;

        public SmsMsgService.UpsertReq toReq(WebOperator operator) {
            return SmsMsgService.UpsertReq.builder()
                    .msg(SmsMsg.builder()
                            .id(id)
                            .templateId(templateId)
                            .templateCode(templateCode)
                            .mobile(mobile)
                            .status(status)
                            .sendTime(sendTime)
                            .reportTime(reportTime)
                            .contentParams(contentParams)
                            .content(content)
                            .bizType(bizType)
                            .bizNo(bizNo)
                            .batchId(batchId)
                            .providerMeta(providerMeta)
                            .failCount(failCount)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新短信消息")
                    .operator(operator)
                    .build();
        }
    }
}
