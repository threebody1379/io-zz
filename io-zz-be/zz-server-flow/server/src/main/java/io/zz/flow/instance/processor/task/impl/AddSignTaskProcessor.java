package io.zz.flow.instance.processor.task.impl;

import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.AbstractInstanceTaskProcessor;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.mdm.person.PersonApi;
import io.zz.flow.instance.runtime.PersonResolver;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 加签（任务动作）：在当前审批节点追加加签人，节点需全员同意后才办结推进。
 * <p>
 * 不新增引擎任务，只在同一 flowableTaskId 下追加 PENDING 记录（sign_type 标识加签类型）：
 * 前加签（加签人先审）、后加签（本人先审）、并行加签（同时审）。
 * 加签人不在引擎候选人中，不参与「按候选人重新对齐待办」的补偿。
 */
@Slf4j
@Component
public class AddSignTaskProcessor extends AbstractInstanceTaskProcessor {

    public AddSignTaskProcessor(InstanceTaskService instanceTaskService,
                                InstanceService instanceService,
                                InstanceTaskMapper instanceTaskMapper,
                                ProcessRuntimeGateway runtimeGateway,
                                InstanceTaskSynchronizer taskSynchronizer,
                                PersonResolver personResolver) {
        super(instanceTaskService, instanceService, instanceTaskMapper,
                runtimeGateway, taskSynchronizer, personResolver);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        Zssert.check(!CollectionUtils.isEmpty(param.getPersonIds()),
                ResultCode.INVALID_PARAMS, "请选择加签人");
        InstanceTask.SignType signType = param.getType() == null
                ? InstanceTask.SignType.PARALLEL : param.getType();

        InstanceTask task = context.requireTask();
        assertOwnedPendingTask(task, operator, "加签");
        Long operatorPersonId = requirePersonId(operator, "请先登录后再加签");

        Zssert.check(runtimeGateway.isTaskActive(task.getFlowableTaskId()),
                ResultCode.INVALID_PARAMS,
                "该审批任务已办结（可能由其他审批人处理），请刷新后查看最新进度");

        // 已在当前节点中的人（本人、会签候选人、已加签的人）不重复加签
        Set<Long> existing = approvalRecords(task).stream()
                .map(InstanceTask::getAssigneePersonId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        List<Long> personIds = param.getPersonIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .filter(personId -> !existing.contains(personId))
                .toList();
        Zssert.check(!personIds.isEmpty(), ResultCode.INVALID_PARAMS,
                "所选人员已在当前节点中，无需加签");
        Map<Long, String> names = personNames(personIds);
        Zssert.check(names.size() == personIds.size(),
                ResultCode.INVALID_PARAMS, "加签人不存在");

        List<Long> addedIds = new ArrayList<>();
        for (Long personId : personIds) {
            // 加签不落地引擎任务：同一 flowableTaskId 下追加待办，全员同意后才办结推进
            InstanceTask record = InstanceTask.builder()
                    .instanceId(task.getInstanceId())
                    .nodeId(task.getNodeId())
                    .nodeName(task.getNodeName())
                    .flowableTaskId(task.getFlowableTaskId())
                    .assigneePersonId(personId)
                    .assigneePersonName(names.get(personId))
                    .status(InstanceTask.Status.PENDING)
                    .signType(signType)
                    .signFromPersonId(operatorPersonId)
                    .signFromPersonName(operator.getOperatorName())
                    .comment(StringUtils.defaultString(param.getComment()))
                    .creator(operator.getOperatorName())
                    .creatorId(operator.getOperatorId())
                    .modifier(operator.getOperatorName())
                    .modifierId(operator.getOperatorId())
                    .build();
            insertTask(record, operator);
            addedIds.add(record.getId());
        }
        log.info("待办已加签：instanceId={}, node={}, type={}, users={}",
                task.getInstanceId(), task.getNodeName(), signType, personIds);

        return ProcessResult.success(InstanceTaskService.AddSignDTO.builder()
                .tasks(taskDTOs(addedIds))
                .build());
    }

    /** 加签参数 */
    @Data
    public static class Param {
        /** 加签人ID（可多人） */
        private List<Long> personIds;
        /** 加签类型：BEFORE 前加签 / AFTER 后加签 / PARALLEL 并行加签（不传按并行） */
        private InstanceTask.SignType type;
        /** 加签说明 */
        private String comment;
    }
}
