package io.zz.flow.instance.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.instance.InstanceProcessor;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.template.entity.Template;
import io.zz.flow.template.service.TemplateService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程实例（申请单）接口：发起、我的申请查询、撤销。
 * <p>
 * 既有 HTTP 端点与请求/返回结构保持不变，这里只做适配：把请求体转成
 * {@link InstanceService.ProcessReq} 交给 {@code InstanceService#process} 按 Action 分发，
 * 再从统一的 ProcessResult 中取回该端点的返回模型。新增动作只需加一个端点 + Action 枚举项 + processor。
 * 查询一律 POST + JSON body，detail 复用 ListReq（id 必填，needTasks=true 时返回审批流水）；
 * 可发起模板列表直接查 {@link TemplateService} 并在本层过滤 / 排序，不占用实例服务的领域方法。
 */
@RestController
@RequestMapping("/instance")
@RequiredArgsConstructor
public class InstanceController {
    private final InstanceService instanceService;
    private final TemplateService templateService;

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
     * 可发起的流程列表：已启用、已发布、非“只能系统发起”的流程模板。
     * <p>
     * 列表只服务于发起页展示，模板查询与过滤直接在本层完成；发起时启用 / 发布 / 发起范围的
     * 校验仍由 {@code StartInstanceProcessor} 兜底，不依赖本端点的过滤结果。
     */
    @PostMapping("/startable")
    public List<TemplateService.TemplateDTO> startable() {
        return templateService.list(TemplateService.ListReq.builder()
                        .status(Template.Status.ENABLED)
                        .limitSize(200)
                        .build())
                .stream()
                // 未发布（设计后未部署）的流程无法启动
                .filter(e -> StringUtils.isNotBlank(e.getFlowableDefId()))
                // 只能系统发起的流程不暴露给用户手动发起
                .filter(e -> !e.getFeatures().contains(Template.Feature.SYSTEM_ONLY))
                .sorted(Comparator.comparingInt(
                        (TemplateService.TemplateDTO e) -> e.getPriority() == null ? 0 : e.getPriority())
                        .thenComparing(Template::getId, Comparator.reverseOrder()))
                .toList();
    }

    /**
     * 发起流程：填写表单后提交，启动 Flowable 流程实例并生成首个节点待办
     */
    @PostMapping("/start")
    public InstanceService.StartDTO start(
            @RequestBody @Validated StartReq req, WebOperator operator) {
        return instanceService.process(req.toProcessReq(operator)).data(InstanceService.StartDTO.class);
    }

    /**
     * 撤销申请：仅发起人本人、审批中的实例可撤销
     */
    @PostMapping("/cancel")
    public InstanceService.CancelDTO cancel(
            @RequestBody @Validated CancelReq req, WebOperator operator) {
        return instanceService.process(req.toProcessReq(operator)).data(InstanceService.CancelDTO.class);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toProcessReq() 转成动作请求。
     */
    @Data
    static class StartReq {
        /** 流程模板ID（必须已启用且已发布） */
        Long templateId;
        /** 申请标题 */
        String title;
        /** 表单数据（同步作为流程变量） */
        Map<String, Object> formData;

        public InstanceService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("templateId", templateId);
            params.put("title", title);
            params.put("formData", formData);
            return InstanceService.ProcessReq.builder()
                    .action(InstanceProcessor.Action.START)
                    .params(params)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class CancelReq {
        /** 流程实例ID */
        Long id;

        public InstanceService.ProcessReq toProcessReq(WebOperator operator) {
            return InstanceService.ProcessReq.builder()
                    .action(InstanceProcessor.Action.CANCEL)
                    .id(id)
                    .operator(operator)
                    .build();
        }
    }
}
