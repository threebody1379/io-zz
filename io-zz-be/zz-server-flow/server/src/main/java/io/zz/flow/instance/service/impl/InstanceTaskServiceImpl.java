package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskBeanConverter;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 审批任务（办理记录）维护：待办/已办查询与审批办理。
 * <p>
 * 办理约束：
 * 1. 仅待审批（PENDING）任务可办理，重复办理直接拒绝；
 * 2. 指定审批人的任务仅本人可办；公共待办（未指定审批人）任一登录用户可签收办理；
 * 3. 同意：办结引擎任务（未签收的自动签收给办理人）推进流程，走完所有节点后实例置为已通过；
 * 4. 驳回：终止引擎流程实例，实例置为已驳回，其余待办全部取消；
 * 5. 同一引擎任务的其余候选待办在办结后置为取消（任一人办结即失效）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstanceTaskServiceImpl extends ServiceImpl<InstanceTaskMapper, InstanceTask>
        implements InstanceTaskService {

    private final InstanceTaskBeanConverter beanConverter;
    private final InstanceService instanceService;
    private final ProcessRuntimeGateway runtimeGateway;
    private final InstanceTaskSynchronizer taskSynchronizer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ApproveDTO approve(ApproveReq req) {
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(req.getOperator().getOperatorId(), "请先登录后再办理");
        Zssert.checkNonNull(req.getId(), "审批任务ID不能为空");
        Zssert.checkNonNull(req.getAction(), "办理动作不能为空");
        WebOperator operator = req.getOperator();
        Long operatorId = operator.getOperatorId();

        InstanceTask task = Optional.ofNullable(getById(req.getId()))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "任务已办理，请勿重复操作");

        InstanceService.InstanceDTO instance = instanceService.list(InstanceService.ListReq.builder()
                        .id(task.getInstanceId()).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无需审批");
        // 指定审批人的任务仅本人可办；公共待办任一登录用户可签收办理
        Zssert.check(task.getAssigneeId() == null || Objects.equals(task.getAssigneeId(), operatorId),
                ResultCode.INVALID_PARAMS, "该任务不由您审批");

        if (req.getAction() == InstanceTask.Action.APPROVED) {
            // 同意：签收（候选/公共任务）后办结，推进流程
            runtimeGateway.completeTask(task.getFlowableTaskId(), operatorId);
            // 同一引擎任务的其余候选待办随之失效
            taskSynchronizer.cancelSiblings(task, operator);
            markDone(task, InstanceTask.Action.APPROVED, req.getComment(), operator);
            if (runtimeGateway.isAlive(instance.getFlowableProcessInstanceId())) {
                // 推进到新节点：生成下一批待办
                instanceService.syncTasks(instance.getId(), operator);
            } else {
                // 实例已结束：自动驳回节点会写入 REFUSE 标记，其余按正常通过处理
                instanceService.finish(instance.getId(),
                        runtimeGateway.isAutoRefused(instance.getFlowableProcessInstanceId())
                                ? Instance.Status.REJECTED : Instance.Status.APPROVED,
                        operator);
            }
        } else {
            // 驳回：终止引擎流程实例，取消其余待办，实例置为已驳回
            String reason = "驳回：" + StringUtils.defaultString(req.getComment());
            runtimeGateway.deleteProcessInstance(instance.getFlowableProcessInstanceId(), reason);
            markDone(task, InstanceTask.Action.REJECTED, req.getComment(), operator);
            taskSynchronizer.cancelPending(instance.getId(), task.getId(), operator);
            instanceService.finish(instance.getId(), Instance.Status.REJECTED, operator);
        }

        // 流程推进 / 结束后补同步已流经抄送节点的抄送记录（幂等）
        instanceService.syncCcs(instance.getId(), operator);

        InstanceTaskDTO approved = list(ListReq.builder().id(task.getId()).needInstance(true).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return ApproveDTO.builder().task(approved).build();
    }

    @Override
    public IPage<InstanceTaskDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<InstanceTask> wrapper = req.toQueryWrapper();
        applyMine(wrapper, req);
        IPage<InstanceTask> page = page(PageConverter.toMybatis(req, InstanceTask.class), wrapper);
        IPage<InstanceTaskDTO> res = page.convert(beanConverter::fromInstanceTask);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<InstanceTaskDTO> list(ListReq req) {
        QueryWrapper<InstanceTask> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        applyMine(wrapper, req);
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<InstanceTaskDTO> list = list(wrapper).stream()
                .map(beanConverter::fromInstanceTask)
                .collect(Collectors.toList());
        assemble(list, req);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(InstanceTask.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * “我的”语义是 OR 条件（assignee = 我 或 公共待办），无法用 @CriteriaField 表达，手工拼接嵌套条件。
     */
    private void applyMine(QueryWrapper<InstanceTask> wrapper, ListReq req) {
        if (!BooleanUtils.isTrue(req.getMine())) {
            return;
        }
        wrapper.nested(w -> w.eq("assignee_id", req.getAssigneeId()).or().isNull("assignee_id"));
    }

    /**
     * 记录本次办理：状态置为已办理并回填动作/意见/办理时间。
     * <p>
     * 公共待办办理时同步回填实际办理人（引擎签收后历史任务也指向该用户）。
     */
    private void markDone(InstanceTask task, InstanceTask.Action action, String comment, WebOperator operator) {
        lambdaUpdate()
                .eq(InstanceTask::getId, task.getId())
                .set(InstanceTask::getStatus, InstanceTask.Status.DONE)
                .set(InstanceTask::getAction, action)
                .set(InstanceTask::getComment, StringUtils.defaultString(comment))
                .set(InstanceTask::getDealTime, LocalDateTime.now())
                .set(InstanceTask::getAssigneeId,
                        task.getAssigneeId() != null ? task.getAssigneeId() : operator.getOperatorId())
                .set(InstanceTask::getAssigneeName,
                        task.getAssigneeName() != null ? task.getAssigneeName() : operator.getOperatorName())
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId())
                .update();
    }

    /**
     * 关联数据一次性批量查（limit 10000），按实例分组挂到 DTO。
     */
    private void assemble(List<InstanceTaskDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedInstance())) {
            return;
        }
        Set<Long> instanceIds = records.stream()
                .map(InstanceTask::getInstanceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (instanceIds.isEmpty()) {
            return;
        }
        Map<Long, InstanceService.InstanceDTO> instanceMap = instanceService.list(
                        InstanceService.ListReq.builder().ids(instanceIds).limitSize(10_000).build())
                .stream()
                .collect(Collectors.toMap(InstanceService.InstanceDTO::getId, e -> e, (a, b) -> a));
        records.forEach(e -> e.setInstance(instanceMap.get(e.getInstanceId())));
    }
}
