package io.zz.flow.instance.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.template.service.TemplateService;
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
 * 流程实例（申请单）接口：发起、我的申请查询、撤销。
 * <p>
 * 发起（/start）为写操作，操作人由登录上下文注入；查询一律 POST + JSON body，
 * detail 复用 ListReq（id 必填，needTasks=true 时返回审批流水）。
 */
@RestController
@RequestMapping("/instance")
@RequiredArgsConstructor
public class InstanceController {
    private final InstanceService instanceService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "statuses", Arrays.stream(Instance.Status.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<InstanceService.InstanceDTO> page(
            @RequestBody InstanceService.PageReq req) {
        return instanceService.page(req);
    }

    @PostMapping("/list")
    public List<InstanceService.InstanceDTO> list(
            @RequestBody InstanceService.ListReq req) {
        return instanceService.list(req);
    }

    @PostMapping("/detail")
    public InstanceService.InstanceDTO detail(
            @RequestBody InstanceService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return instanceService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody InstanceService.StatReq req) {
        return instanceService.stat(req);
    }

    /**
     * 可发起的流程列表：已启用、已发布、非“只能系统发起”的流程模板
     */
    @PostMapping("/startable")
    public List<TemplateService.TemplateDTO> startable() {
        return instanceService.startable();
    }

    /**
     * 发起流程：填写表单后提交，启动 Flowable 流程实例并生成首个节点待办
     */
    @PostMapping("/start")
    public InstanceService.StartDTO start(
            @RequestBody @Validated StartReq req, WebOperator operator) {
        return instanceService.start(req.toReq(operator));
    }

    /**
     * 撤销申请：仅发起人本人、审批中的实例可撤销
     */
    @PostMapping("/cancel")
    public InstanceService.CancelDTO cancel(
            @RequestBody @Validated CancelReq req, WebOperator operator) {
        return instanceService.cancel(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class StartReq {
        /** 流程模板ID（必须已启用且已发布） */
        Long templateId;
        /** 申请标题 */
        String title;
        /** 表单数据（同步作为流程变量） */
        Map<String, Object> formData;

        public InstanceService.StartReq toReq(WebOperator operator) {
            return InstanceService.StartReq.builder()
                    .templateId(templateId)
                    .title(title)
                    .formData(formData)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class CancelReq {
        /** 流程实例ID */
        Long id;

        public InstanceService.CancelReq toReq(WebOperator operator) {
            return InstanceService.CancelReq.builder()
                    .id(id)
                    .operator(operator)
                    .build();
        }
    }
}
