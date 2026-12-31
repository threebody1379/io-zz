package io.zz.infra.mcs.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.mcs.api.McsMsgApi;
import io.zz.infra.mcs.entity.McsMsg;
import io.zz.infra.mcs.service.McsMsgService;
import io.zz.infra.mcs.service.McsRuleService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.web.context.IgnoreAuth;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 消息记录：管理端查询与发送。
 * <p>
 * upsert 即"向某用户发送一条消息"（按规则渲染 + 渠道日志 + 事件）；批量群发由上层循环调用。
 */
@RestController
@RequestMapping("/mcs-msg")
@RequiredArgsConstructor
public class McsMsgController implements McsMsgApi {
    private final McsMsgService mcsMsgService;
    private final McsRuleService mcsRuleService;

    @PostMapping("/page")
    public IPage<McsMsgService.McsMsgDTO> page(@RequestBody McsMsgService.PageReq req, WebOperator operator) {
        req.setOperator(operator);
        return mcsMsgService.page(req);
    }

    @PostMapping("/list")
    public List<McsMsgService.McsMsgDTO> list(@RequestBody McsMsgService.ListReq req, WebOperator operator) {
        req.setOperator(operator);
        return mcsMsgService.list(req);
    }

    @PostMapping("/detail")
    public McsMsgService.McsMsgDTO detail(@RequestBody McsMsgService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return mcsMsgService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /**
     * 发送一条消息：mcsRuleId 非空按规则渲染并多渠道投递；为空则直发（仅站内信），title/content 必填。
     */
    @PostMapping("/upsert")
    public McsMsgService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return mcsMsgService.upsert(req.toReq(operator));
    }

    @IgnoreAuth
    @Override
    @PostMapping("/send")
    public void send(SendReq req) {
        WebOperator operator = ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS);
        McsRuleService.McsRuleDTO rule = mcsRuleService.list(McsRuleService.ListReq.builder()
                        .code(req.getRuleCode())
                        .build()).stream().findFirst()
                .filter(p -> p.getStatus() == EnableEnum.ENABLE)
                .orElseThrow(() -> ResultCode.RUNTIME_EXCEPTION.toException("规则不存在"));
        mcsMsgService.upsert(McsMsgService.UpsertReq.builder()
                .msg(McsMsg.builder()
                        .mcsRuleId(rule.getId())
                        .accountId(req.getAccountId())
                        .params(req.getParams())
                        .bizType(req.getBizType())
                        .bizNo(req.getBizNo())
                        .build())
                .operator(operator)
                .build());
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long mcsRuleId;
        Long accountId;
        String title;
        String content;
        Map<String, Object> params;
        String bizType;
        String bizNo;

        public McsMsgService.UpsertReq toReq(WebOperator operator) {
            return McsMsgService.UpsertReq.builder()
                    .msg(McsMsg.builder()
                            .id(id)
                            .mcsRuleId(mcsRuleId)
                            .accountId(accountId)
                            .title(title)
                            .content(content)
                            .params(params)
                            .bizType(bizType)
                            .bizNo(bizNo)
                            .build())
                    .scene("发送消息")
                    .operator(operator)
                    .build();
        }
    }
}
