package io.zz.infra.mcs.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.mcs.entity.McsMsgLog;
import io.zz.infra.mcs.entity.McsRule;
import io.zz.infra.mcs.service.McsMsgLogService;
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

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 消息推送日志：管理端查询 + C 端"我的消息/未读"，upsert 仅用于状态修改（确认已读）。
 */
@RestController
@RequestMapping("/mcs-msg-log")
@RequiredArgsConstructor
public class McsMsgLogController {
    private final McsMsgLogService mcsMsgLogService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> pushTypes = Arrays.stream(McsRule.PushType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(McsMsgLog.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("pushTypes", pushTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<McsMsgLogService.McsMsgLogDTO> page(@RequestBody McsMsgLogService.PageReq req, WebOperator operator) {
        req.setOperator(operator);
        return mcsMsgLogService.page(req);
    }

    @PostMapping("/list")
    public List<McsMsgLogService.McsMsgLogDTO> list(@RequestBody McsMsgLogService.ListReq req, WebOperator operator) {
        req.setOperator(operator);
        return mcsMsgLogService.list(req);
    }

    @PostMapping("/detail")
    public McsMsgLogService.McsMsgLogDTO detail(@RequestBody McsMsgLogService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return mcsMsgLogService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /**
     * 仅允许修改状态：只接收 id + status；改为 CONFIRMED 时同步写入 confirmTime。
     */
    @PostMapping("/upsert")
    public McsMsgLogService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return mcsMsgLogService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        McsMsgLog.Status status;

        public McsMsgLogService.UpsertReq toReq(WebOperator operator) {
            return McsMsgLogService.UpsertReq.builder()
                    .log(McsMsgLog.builder()
                            .id(id)
                            .status(status)
                            .build())
                    .scene(status == McsMsgLog.Status.CONFIRMED ? "确认已读" : "更新状态")
                    .operator(operator)
                    .build();
        }
    }
}