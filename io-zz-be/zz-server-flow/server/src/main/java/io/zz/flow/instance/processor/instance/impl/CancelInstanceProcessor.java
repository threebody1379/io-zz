package io.zz.flow.instance.processor.instance.impl;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.instance.AbstractInstanceProcessor;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.PersonResolver;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 撤销申请（实例动作）：仅发起人本人、审批中的实例可撤销；终止 Flowable 流程实例、
 * 取消全部待办并回填 CANCELLED 终态。
 * <p>
 * 实例由入口按 {@link io.zz.flow.instance.processor.instance.InstanceProcessor.Action#CANCEL} 预加载，
 * 本动作没有额外参数。
 */
@Slf4j
@Component
public class CancelInstanceProcessor extends AbstractInstanceProcessor {

    public CancelInstanceProcessor(InstanceService instanceService,
                                   ProcessRuntimeGateway runtimeGateway,
                                   InstanceTaskSynchronizer taskSynchronizer,
                                   PersonResolver personResolver) {
        super(instanceService, runtimeGateway, taskSynchronizer, personResolver);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        InstanceService.InstanceDTO instance = context.requireInstance();
        WebOperator operator = context.getOperator();
        Long operatorPersonId = requirePersonId(operator, "请先登录后再操作");

        // 仅发起人本人可撤销
        Zssert.check(Objects.equals(instance.getApplicantPersonId(), operatorPersonId),
                ResultCode.INVALID_PARAMS, "只有发起人可以撤销该申请");
        Zssert.check(instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，不能撤销");

        // 终止引擎实例（级联删除运行时任务），并取消本实例全部待办
        runtimeGateway.deleteProcessInstance(instance.getFlowableProcessInstanceId(), "发起人撤销");
        taskSynchronizer.cancelPending(instance.getId(), null, operator);
        instanceService.finish(instance.getId(), Instance.Status.CANCELLED, operator);

        log.info("申请已撤销：instanceId={}, personId={}", instance.getId(), operatorPersonId);
        return ProcessResult.success(InstanceService.CancelDTO.builder()
                .instance(reload(instance.getId()))
                .build());
    }
}
