package io.zz.flow.instance.processor.instance.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.instance.AbstractInstanceProcessor;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.template.entity.Template;
import io.zz.flow.template.service.TemplateService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.engine.runtime.ProcessInstance;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 发起流程（实例动作）：校验模板 → 落库申请单 → 启动 Flowable → 回填引擎实例ID → 同步首个节点待办/抄送。
 * <p>
 * 写入约束：模板必须已启用、已发布（flowableDefId 存在）且非「只能系统发起」；申请单号由系统生成
 * （租户内唯一）兼作 Flowable 业务键；表单数据快照落库并原样作为流程变量（条件分支表达式依赖）。
 */
@Slf4j
@Component
public class StartInstanceProcessor extends AbstractInstanceProcessor {

    private final TemplateService templateService;
    private final InstanceMapper instanceMapper;

    public StartInstanceProcessor(InstanceService instanceService,
                                  ProcessRuntimeGateway runtimeGateway,
                                  InstanceTaskSynchronizer taskSynchronizer,
                                  TemplateService templateService,
                                  InstanceMapper instanceMapper) {
        super(instanceService, runtimeGateway, taskSynchronizer);
        this.templateService = templateService;
        this.instanceMapper = instanceMapper;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        requireOperatorId(operator, "请先登录后再发起流程");
        Zssert.checkNonNull(param.getTemplateId(), "流程ID不能为空");
        Zssert.checkStringNotEmpty(param.getTitle(), "申请标题不能为空");

        TemplateService.TemplateDTO template = templateService.list(TemplateService.ListReq.builder()
                        .id(param.getTemplateId()).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(template.getStatus() == Template.Status.ENABLED,
                ResultCode.INVALID_PARAMS, "流程[{}]未启用，不能发起", template.getName());
        Zssert.check(StringUtils.isNotBlank(template.getFlowableDefId()),
                ResultCode.INVALID_PARAMS, "流程[{}]尚未发布，请先发布流程定义", template.getName());
        Zssert.check(!template.getFeatures().contains(Template.Feature.SYSTEM_ONLY),
                ResultCode.INVALID_PARAMS, "流程[{}]只能由系统发起", template.getName());

        // 申请单号：租户内唯一，同时作为 Flowable 业务键（businessKey）
        String code = IdWorker.getIdStr(Instance.class);
        Instance instance = Instance.builder()
                .code(code)
                .title(param.getTitle())
                .templateId(template.getId())
                .templateCode(StringUtils.defaultString(template.getCode()))
                .templateName(StringUtils.defaultString(template.getName()))
                .formId(template.getFormId())
                .flowableDefId(template.getFlowableDefId())
                .formData(param.getFormData())
                .applicantId(operator.getOperatorId())
                .applicantName(operator.getOperatorName())
                .orgId(operator.getOperatorOrgId())
                .orgName(operator.getOperatorOrgName())
                .status(Instance.Status.RUNNING)
                .startTime(LocalDateTime.now())
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .modifier(operator.getOperatorName())
                .modifierId(operator.getOperatorId())
                .build();
        instanceMapper.insert(instance);

        // 启动流程实例：按模板当前 flowableDefId（指定版本）启动，表单数据作为流程变量
        ProcessInstance processInstance = runtimeGateway.start(
                template.getFlowableDefId(), code, operator.getOperatorId(), param.getFormData());
        // 回填引擎流程实例ID（insert 时尚未启动，靠 DB 默认值兜底，这里显式更新）
        instanceMapper.update(null, Wrappers.<Instance>lambdaUpdate()
                .eq(Instance::getId, instance.getId())
                .set(Instance::getFlowableProcessInstanceId, processInstance.getId()));
        instance.setFlowableProcessInstanceId(processInstance.getId());

        // 同步首个节点的待办记录与已流经抄送节点的抄送记录
        instanceService.syncTasks(instance.getId(), operator);
        instanceService.syncCcs(instance.getId(), operator);
        // 无人工节点（流程直达结束）：区分「自动驳回」终止与正常走完
        if (!runtimeGateway.isAlive(instance.getFlowableProcessInstanceId())) {
            instanceService.finish(instance.getId(),
                    runtimeGateway.isAutoRefused(instance.getFlowableProcessInstanceId())
                            ? Instance.Status.REJECTED : Instance.Status.APPROVED,
                    operator);
        }

        InstanceService.InstanceDTO started = reload(instance.getId());
        log.info("流程已发起：instanceId={}, code={}, template={}", instance.getId(), code, template.getName());
        return ProcessResult.success(InstanceService.StartDTO.builder().instance(started).build());
    }

    /** 发起参数：与 HTTP 请求体字段一致。 */
    @Data
    public static class Param {
        /** 流程模板ID（必须已启用且已发布） */
        private Long templateId;
        /** 申请标题 */
        private String title;
        /** 表单数据（同时作为流程变量，供条件分支表达式使用） */
        private Map<String, Object> formData;
    }
}
