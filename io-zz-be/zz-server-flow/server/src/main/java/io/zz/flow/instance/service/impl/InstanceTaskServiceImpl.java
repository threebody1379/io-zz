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
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.uc.user.UserApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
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
 * 5. 同一引擎任务的其余候选待办在办结后置为取消（任一人办结即失效）；
 * 6. 转交 / 委托 / 解除委托都只改归属（原地改派），不新增记录，会签阈值与顺序轮次不变；
 * 7. 加签在同一引擎任务下追加待办记录，节点因此改为「全员同意」才办结，加签人按类型排出先后。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstanceTaskServiceImpl extends ServiceImpl<InstanceTaskMapper, InstanceTask>
        implements InstanceTaskService {

    private final InstanceBeanConverter beanConverter;
    private final InstanceService instanceService;
    private final UserApi userApi;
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
            // 办理人节点：先按字段权限校验并落库表单修改（非法值直接拒绝，不推进流程）
            applyFormData(task, instance, req.getFormData(), operator);
            ProcessRuntimeGateway.TaskPolicy policy = runtimeGateway.taskPolicy(
                    instance.getFlowableDefId(), task.getNodeId());
            // 会签（并行 / 顺序，全部同意）与「有加签人」的节点：未达通过阈值前只落办理记录，
            // 不办结引擎任务，其余审批人的待办保持有效；达到阈值时才办结并推进流程。
            // 驳回不分会签与或签：任一审批人驳回即终止流程（一票否决），走下面的驳回分支
            if (multiApprove(task, policy)) {
                assertApproveOrder(task, policy);
                assertSignOrder(task);
                if (!reachThreshold(task, policy)) {
                    markDone(task, InstanceTask.Action.APPROVED, req.getComment(), operator);
                    instanceService.syncCcs(instance.getId(), operator);
                    log.info("会签 / 加签未达通过阈值，暂不推进流程：instanceId={}, node={}, flowableTaskId={}",
                            instance.getId(), task.getNodeName(), task.getFlowableTaskId());
                    return approveResult(task);
                }
            }
            // 并发兜底：会签/或签可能已被其他审批人办结，给出明确提示而不是引擎异常
            Zssert.check(runtimeGateway.isTaskActive(task.getFlowableTaskId()),
                    ResultCode.INVALID_PARAMS,
                    "该审批任务已办结（可能由其他审批人处理），请刷新后查看最新进度");
            // 同意：签收（候选/公共任务）后办结，推进流程
            runtimeGateway.completeTask(task.getFlowableTaskId(), operatorId);
            // 同一引擎任务的其余候选待办随之失效
            taskSynchronizer.cancelSiblings(task, operator);
            markDone(task, InstanceTask.Action.APPROVED, req.getComment(), operator);
            // 推进到新节点：生成下一批待办（无人节点会自动通过，可能一次走完整个流程）
            boolean alive = runtimeGateway.isAlive(instance.getFlowableProcessInstanceId());
            if (alive) {
                instanceService.syncTasks(instance.getId(), operator);
                alive = runtimeGateway.isAlive(instance.getFlowableProcessInstanceId());
            }
            if (!alive) {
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

        return approveResult(task);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public TransferDTO transfer(TransferReq req, WebOperator operator) {
        Zssert.checkNonNull(req, ResultCode.INVALID_PARAMS, "转交参数不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        Zssert.checkNonNull(operator.getOperatorId(), "请先登录后再转交");
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "审批任务ID不能为空");
        Zssert.checkNonNull(req.getTargetUserId(), ResultCode.INVALID_PARAMS, "请选择转交人");

        InstanceTask task = getById(req.getId());
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "审批任务不存在");
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法转交");
        Zssert.check(task.getAssigneeId() != null,
                ResultCode.INVALID_PARAMS, "公共待办请先签收后再转交");
        Zssert.check(task.getAssigneeId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能转交自己的待办");

        Long targetUserId = req.getTargetUserId();
        Zssert.check(!targetUserId.equals(task.getAssigneeId()),
                ResultCode.INVALID_PARAMS, "不能转交给自己");

        UserApi.UserVO target = fetchUser(targetUserId);
        Zssert.checkNonNull(target, ResultCode.INVALID_PARAMS, "转交人不存在");
        String targetName = displayName(target);

        InstanceService.InstanceDTO instance = instanceService.list(
                        InstanceService.ListReq.builder().id(task.getInstanceId()).build())
                .stream().findFirst().orElse(null);
        Zssert.check(instance != null && instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无法转交");
        // 会签：目标人已在当前节点中时无需转交
        Zssert.check(!hasApprovalRecord(task.getFlowableTaskId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该人员已在当前节点中，无需转交");

        Zssert.check(runtimeGateway.transferTask(task.getFlowableTaskId(),
                        task.getAssigneeId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该任务已被处理，请刷新后重试");

        // 原地改派：记录归属改为目标人，顺序会签的轮次与会签记录总数都不变，
        // 转出人因此查不到该待办；转交痕迹保留在审批意见与修改人上
        applyTransfer(task, targetUserId, targetName, req.getComment(), operator);
        log.info("待办已转交：instanceId={}, node={}, from={}, to={}",
                task.getInstanceId(), task.getNodeName(), task.getAssigneeId(), targetUserId);

        InstanceTaskDTO dto = list(ListReq.builder().id(task.getId()).needInstance(true).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return TransferDTO.builder().task(dto).assigneeName(targetName).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public DelegateDTO delegate(DelegateReq req, WebOperator operator) {
        Zssert.checkNonNull(req, ResultCode.INVALID_PARAMS, "委托参数不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        Zssert.checkNonNull(operator.getOperatorId(), "请先登录后再委托");
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "审批任务ID不能为空");
        Zssert.checkNonNull(req.getTargetUserId(), ResultCode.INVALID_PARAMS, "请选择代办人");

        InstanceTask task = getById(req.getId());
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "审批任务不存在");
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法委托");
        Zssert.check(task.getAssigneeId() != null,
                ResultCode.INVALID_PARAMS, "公共待办请先签收后再委托");
        Zssert.check(task.getAssigneeId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能委托自己的待办");

        Long targetUserId = req.getTargetUserId();
        Zssert.check(!targetUserId.equals(task.getAssigneeId()),
                ResultCode.INVALID_PARAMS, "不能委托给自己");
        // 会签 / 加签：目标人已在当前节点中时无需再委托
        Zssert.check(!hasApprovalRecord(task.getFlowableTaskId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该人员已在当前节点中，无需委托");

        InstanceService.InstanceDTO instance = instanceService.list(
                        InstanceService.ListReq.builder().id(task.getInstanceId()).build())
                .stream().findFirst().orElse(null);
        Zssert.check(instance != null && instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无法委托");

        UserApi.UserVO target = fetchUser(targetUserId);
        Zssert.checkNonNull(target, ResultCode.INVALID_PARAMS, "代办人不存在");
        String targetName = displayName(target);

        Zssert.check(runtimeGateway.delegateTask(task.getFlowableTaskId(),
                        task.getAssigneeId(), targetUserId),
                ResultCode.INVALID_PARAMS, "该任务已被处理，请刷新后重试");

        // 原地改派：owner 记录委托人（链式委托保留最初的委托人），assignee 改为代办人。
        // 不新增记录，会签阈值与顺序轮次都不变；委托人仍可按 ownerId 查到「委托出去」的待办
        Long ownerId = task.getOwnerId() != null ? task.getOwnerId() : task.getAssigneeId();
        String ownerName = StringUtils.defaultIfBlank(task.getOwnerName(), operator.getOperatorName());
        lambdaUpdate()
                .eq(InstanceTask::getId, task.getId())
                .set(InstanceTask::getOwnerId, ownerId)
                .set(InstanceTask::getOwnerName, ownerName)
                .set(InstanceTask::getAssigneeId, targetUserId)
                .set(InstanceTask::getAssigneeName, targetName)
                .set(InstanceTask::getDelegateTime, LocalDateTime.now())
                .set(InstanceTask::getComment, handoverComment("委托给", targetName, req.getComment()))
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId())
                .update();
        log.info("待办已委托：instanceId={}, node={}, owner={}, assignee={}",
                task.getInstanceId(), task.getNodeName(), ownerId, targetUserId);

        InstanceTaskDTO dto = list(ListReq.builder().id(task.getId()).needInstance(true).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return DelegateDTO.builder().task(dto).ownerName(ownerName).assigneeName(targetName).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public DelegateDTO undelegate(UndelegateReq req, WebOperator operator) {
        Zssert.checkNonNull(req, ResultCode.INVALID_PARAMS, "解除委托参数不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        Zssert.checkNonNull(operator.getOperatorId(), "请先登录后再操作");
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "审批任务ID不能为空");

        InstanceTask task = getById(req.getId());
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "审批任务不存在");
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法解除委托");
        Zssert.check(task.getOwnerId() != null,
                ResultCode.INVALID_PARAMS, "该任务不在委托中");
        // 委托人可收回，代办人可退回
        Zssert.check(Objects.equals(task.getOwnerId(), operator.getOperatorId())
                        || Objects.equals(task.getAssigneeId(), operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只有委托人本人或代办人可解除委托");

        Zssert.check(runtimeGateway.resolveDelegation(task.getFlowableTaskId(), task.getOwnerId()),
                ResultCode.INVALID_PARAMS, "该任务已不在委托中，请刷新后重试");

        String ownerName = StringUtils.defaultIfBlank(task.getOwnerName(), operator.getOperatorName());
        lambdaUpdate()
                .eq(InstanceTask::getId, task.getId())
                .set(InstanceTask::getAssigneeId, task.getOwnerId())
                .set(InstanceTask::getAssigneeName, ownerName)
                .set(InstanceTask::getOwnerId, null)
                .set(InstanceTask::getOwnerName, null)
                .set(InstanceTask::getDelegateTime, null)
                .set(InstanceTask::getComment, handoverComment("解除委托，回到", ownerName, req.getComment()))
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId())
                .update();
        log.info("委托已解除：instanceId={}, node={}, owner={}", task.getInstanceId(), task.getNodeName(), ownerName);

        InstanceTaskDTO dto = list(ListReq.builder().id(task.getId()).needInstance(true).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return DelegateDTO.builder().task(dto).assigneeName(ownerName).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public AddSignDTO addSign(AddSignReq req, WebOperator operator) {
        Zssert.checkNonNull(req, ResultCode.INVALID_PARAMS, "加签参数不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        Zssert.checkNonNull(operator.getOperatorId(), "请先登录后再加签");
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "审批任务ID不能为空");
        Zssert.check(!CollectionUtils.isEmpty(req.getUserIds()),
                ResultCode.INVALID_PARAMS, "请选择加签人");
        InstanceTask.SignType signType = req.getType() == null
                ? InstanceTask.SignType.PARALLEL : req.getType();

        InstanceTask task = getById(req.getId());
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "审批任务不存在");
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结，无法加签");
        Zssert.check(task.getAssigneeId() != null,
                ResultCode.INVALID_PARAMS, "公共待办请先签收后再加签");
        Zssert.check(task.getAssigneeId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能给自己的待办加签");

        InstanceService.InstanceDTO instance = instanceService.list(
                        InstanceService.ListReq.builder().id(task.getInstanceId()).build())
                .stream().findFirst().orElse(null);
        Zssert.check(instance != null && instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，无法加签");
        Zssert.check(runtimeGateway.isTaskActive(task.getFlowableTaskId()),
                ResultCode.INVALID_PARAMS,
                "该审批任务已办结（可能由其他审批人处理），请刷新后查看最新进度");

        // 已在当前节点中的人（本人、会签候选人、已加签的人）不重复加签
        Set<Long> existing = approvalRecords(task).stream()
                .map(InstanceTask::getAssigneeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        List<Long> userIds = req.getUserIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .filter(userId -> !existing.contains(userId))
                .toList();
        Zssert.check(!userIds.isEmpty(), ResultCode.INVALID_PARAMS,
                "所选人员已在当前节点中，无需加签");
        Map<Long, String> names = userNames(userIds);
        Zssert.check(names.size() == userIds.size(),
                ResultCode.INVALID_PARAMS, "加签人不存在");

        List<Long> addedIds = new ArrayList<>();
        for (Long userId : userIds) {
            // 加签不落地引擎任务：同一 flowableTaskId 下追加待办，全员同意后才办结推进
            InstanceTask record = InstanceTask.builder()
                    .instanceId(task.getInstanceId())
                    .nodeId(task.getNodeId())
                    .nodeName(task.getNodeName())
                    .flowableTaskId(task.getFlowableTaskId())
                    .assigneeId(userId)
                    .assigneeName(names.get(userId))
                    .status(InstanceTask.Status.PENDING)
                    .signType(signType)
                    .signFromId(operator.getOperatorId())
                    .signFromName(operator.getOperatorName())
                    .comment(StringUtils.defaultString(req.getComment()))
                    .creator(operator.getOperatorName())
                    .creatorId(operator.getOperatorId())
                    .modifier(operator.getOperatorName())
                    .modifierId(operator.getOperatorId())
                    .build();
            baseMapper.insert(record);
            addedIds.add(record.getId());
        }
        log.info("待办已加签：instanceId={}, node={}, type={}, users={}",
                task.getInstanceId(), task.getNodeName(), signType, userIds);

        List<InstanceTaskDTO> tasks = list(ListReq.builder().ids(new HashSet<>(addedIds)).build());
        return AddSignDTO.builder().tasks(tasks).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public CancelSignDTO cancelSign(CancelSignReq req, WebOperator operator) {
        Zssert.checkNonNull(req, ResultCode.INVALID_PARAMS, "撤回加签参数不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        Zssert.checkNonNull(operator.getOperatorId(), "请先登录后再撤回加签");
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "审批任务ID不能为空");

        InstanceTask task = getById(req.getId());
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "审批任务不存在");
        Zssert.check(task.getStatus() == InstanceTask.Status.PENDING,
                ResultCode.INVALID_PARAMS, "该任务已办结或已取消，无法撤回加签");

        List<Long> userIds = Optional.ofNullable(req.getUserIds()).orElse(List.of())
                .stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<InstanceTask> signs = filterCancellableSigns(
                approvalRecords(task), operator.getOperatorId(), userIds);
        Zssert.check(!signs.isEmpty(), ResultCode.INVALID_PARAMS,
                "没有可撤回的加签（加签人可能已办理）");

        List<Long> cancelledIds = new ArrayList<>();
        for (InstanceTask sign : signs) {
            // 加签人同时点同意时以先到者为准：带 status 条件更新，避免把已办理的记录改成已取消
            boolean cancelled = lambdaUpdate()
                    .eq(InstanceTask::getId, sign.getId())
                    .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                    .set(InstanceTask::getStatus, InstanceTask.Status.CANCELLED)
                    .set(InstanceTask::getComment, cancelSignComment(sign.getAssigneeName(), req.getComment()))
                    .set(InstanceTask::getModifier, operator.getOperatorName())
                    .set(InstanceTask::getModifierId, operator.getOperatorId())
                    .update();
            if (cancelled) {
                cancelledIds.add(sign.getId());
            }
        }
        Zssert.check(!cancelledIds.isEmpty(), ResultCode.INVALID_PARAMS, "加签人已办理，无法撤回");

        // 撤回后是否仍处于加签口径：决定节点按全员同意还是按节点策略统计
        boolean hasAddedSign = hasAddedSign(task);
        log.info("加签已撤回：instanceId={}, node={}, count={}, remainSign={}",
                task.getInstanceId(), task.getNodeName(), cancelledIds.size(), hasAddedSign);

        List<InstanceTaskDTO> tasks = list(ListReq.builder().ids(new HashSet<>(cancelledIds)).build());
        return CancelSignDTO.builder().tasks(tasks).hasAddedSign(hasAddedSign).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public int applyTimeouts(Long instanceId, WebOperator operator) {
        if (instanceId == null) {
            return 0;
        }
        List<InstanceTask> pendings = lambdaQuery()
                .eq(InstanceTask::getInstanceId, instanceId)
                .eq(InstanceTask::getStatus, InstanceTask.Status.PENDING)
                .orderByAsc(InstanceTask::getId)
                .list();
        if (CollectionUtils.isEmpty(pendings)) {
            return 0;
        }
        InstanceService.InstanceDTO instance = instanceService.list(
                        InstanceService.ListReq.builder().id(instanceId).build())
                .stream().findFirst().orElse(null);
        if (instance == null || instance.getStatus() != Instance.Status.RUNNING) {
            return 0;
        }
        int handled = 0;
        for (InstanceTask task : pendings) {
            ProcessRuntimeGateway.TaskPolicy policy = runtimeGateway.taskPolicy(
                    instance.getFlowableDefId(), task.getNodeId());
            ProcessRuntimeGateway.TaskPolicy.Timeout timeout = policy.effectiveTimeout();
            if (timeout == null) {
                continue;
            }
            // 顺序会签只允许当前轮到的审批人超时处理，避免后序人员被提前「代签」打乱顺序
            if (ProcessRuntimeGateway.TaskPolicy.NEXT.equals(policy.taskMode())
                    && !isApproveTurn(task, pendings)) {
                continue;
            }
            LocalDateTime deadline = timeout.deadlineOf(task.getCreateTime());
            if (deadline == null || deadline.isAfter(LocalDateTime.now())) {
                continue;
            }
            if (ProcessRuntimeGateway.TaskPolicy.TO_REFUSE.equals(timeout.getType())) {
                // 超时自动驳回：终止流程实例并回填终态，其余待办取消
                runtimeGateway.deleteProcessInstance(instance.getFlowableProcessInstanceId(),
                        "审批超时自动驳回");
                markDone(task, InstanceTask.Action.REJECTED, "审批超时自动驳回", operator);
                taskSynchronizer.cancelPending(instanceId, task.getId(), operator);
                instanceService.finish(instanceId, Instance.Status.REJECTED, operator);
                handled++;
                break;
            }
            if (ProcessRuntimeGateway.TaskPolicy.NOTIFY.equals(timeout.getType())) {
                // 催办依赖消息通道，当前未接入：跳过（避免每轮重复提醒）
                continue;
            }
            // 默认 TO_PASS：超时自动通过
            // 会签 / 有加签人的节点里超时只代表该审批人投同意票，未达阈值时不能办结引擎任务（其余人仍需审批）
            if (multiApprove(task, policy) && !reachThreshold(task, policy)) {
                markDone(task, InstanceTask.Action.APPROVED, "审批超时自动通过", operator);
                handled++;
                log.info("会签超时自动通过（未达阈值，继续等待其余审批人）：instanceId={}, node={}",
                        instanceId, task.getNodeName());
                continue;
            }
            try {
                runtimeGateway.completeTask(task.getFlowableTaskId(), null);
            } catch (Exception e) {
                log.warn("审批超时自动通过失败（任务可能已办结）：flowableTaskId={}", task.getFlowableTaskId(), e);
                continue;
            }
            taskSynchronizer.cancelSiblings(task, operator);
            markDone(task, InstanceTask.Action.APPROVED, "审批超时自动通过", operator);
            handled++;
            log.info("审批超时自动通过：instanceId={}, node={}", instanceId, task.getNodeName());
        }
        return handled;
    }

    /** 同一引擎任务下是否已有该用户的有效记录（会签去重） */
    private boolean hasApprovalRecord(String flowableTaskId, Long assigneeId) {
        if (StringUtils.isBlank(flowableTaskId) || assigneeId == null) {
            return false;
        }
        return lambdaQuery()
                .eq(InstanceTask::getFlowableTaskId, flowableTaskId)
                .eq(InstanceTask::getAssigneeId, assigneeId)
                .ne(InstanceTask::getStatus, InstanceTask.Status.CANCELLED)
                .count() > 0;
    }

    /**
     * 原地改派待办受理人
     * @description 不新增记录：会签按「同一任务下非取消记录」统计通过人数，新增会让分母多一条；
     * 顺序会签按记录ID 判定轮次，新增会让被转交人排到队尾。转交原因写入审批意见，修改人记录转出人
     */
    private void applyTransfer(InstanceTask task, Long targetUserId, String targetName,
                               String comment, WebOperator operator) {
        lambdaUpdate()
                .eq(InstanceTask::getId, task.getId())
                .set(InstanceTask::getAssigneeId, targetUserId)
                .set(InstanceTask::getAssigneeName, targetName)
                .set(InstanceTask::getComment, handoverComment("转交给", targetName, comment))
                .set(InstanceTask::getModifier, operator.getOperatorName())
                .set(InstanceTask::getModifierId, operator.getOperatorId())
                .update();
    }

    /** 归属变更留痕：动作 + 目标人 + 说明（转交 / 委托 / 解除委托共用） */
    private String handoverComment(String action, String targetName, String comment) {
        return action + " " + targetName
                + (StringUtils.isBlank(comment) ? "" : "：" + comment.trim());
    }

    /**
     * 可撤回的加签记录（纯函数，便于单测）
     *
     * @param records    同一引擎任务下的审批记录
     * @param operatorId 操作人
     * @param userIds    只撤指定加签人（为空则不限）
     * @description 加签人已办理的不可撤回；加签发起人与加签人本人各自可撤回自己的加签
     */
    static List<InstanceTask> filterCancellableSigns(List<InstanceTask> records, Long operatorId,
                                                     List<Long> userIds) {
        return records.stream()
                .filter(record -> record.getSignType() != null)
                .filter(record -> record.getStatus() == InstanceTask.Status.PENDING)
                .filter(record -> CollectionUtils.isEmpty(userIds)
                        || userIds.contains(record.getAssigneeId()))
                .filter(record -> Objects.equals(record.getSignFromId(), operatorId)
                        || Objects.equals(record.getAssigneeId(), operatorId))
                .toList();
    }

    /** 撤回加签留痕：被撤回的加签人 + 原因 */
    private String cancelSignComment(String targetName, String comment) {
        String prefix = "撤回加签：" + StringUtils.defaultIfBlank(targetName, "未知用户");
        return StringUtils.isBlank(comment) ? prefix : prefix + "，" + comment.trim();
    }

    /** 按 ID 查单个用户（转交 / 委托的目标人校验） */
    private UserApi.UserVO fetchUser(Long userId) {
        if (userId == null) {
            return null;
        }
        return userApi.list(UserApi.ListByIdsReq.builder().ids(Set.of(userId)).build())
                .stream().findFirst().orElse(null);
    }

    /** 按 ID 批量查用户显示名（昵称优先，其次登录名；查不到的人不会出现在结果中） */
    private Map<Long, String> userNames(List<Long> userIds) {
        if (CollectionUtils.isEmpty(userIds)) {
            return Map.of();
        }
        return userApi.list(UserApi.ListByIdsReq.builder().ids(new HashSet<>(userIds)).build())
                .stream()
                .filter(user -> user.getId() != null)
                .collect(Collectors.toMap(UserApi.UserVO::getId, this::displayName));
    }

    /** 用户显示名：昵称 → 登录名 → ID，保证非空（姓名要落库） */
    private String displayName(UserApi.UserVO user) {
        return StringUtils.defaultIfBlank(
                StringUtils.defaultIfBlank(user.getNickName(), user.getUsername()),
                String.valueOf(user.getId()));
    }

    /** 办理结果返回（回查任务最新状态） */
    private ApproveDTO approveResult(InstanceTask task) {
        InstanceTaskDTO approved = list(ListReq.builder().id(task.getId()).needInstance(true).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return ApproveDTO.builder().task(approved).build();
    }

    /**
     * 同一引擎任务的审批记录（已取消的不计入会签统计）
     * <p>
     * 一个 Flowable 任务对应多条候选待办记录，会签按这些记录的办理情况累计。
     */
    private List<InstanceTask> approvalRecords(InstanceTask task) {
        return lambdaQuery()
                .eq(InstanceTask::getFlowableTaskId, task.getFlowableTaskId())
                .ne(InstanceTask::getStatus, InstanceTask.Status.CANCELLED)
                .list();
    }

    /**
     * 是否需要全员同意才办结引擎任务：会签节点，或当前任务已被加签。
     * <p>
     * 加签的意义就是追加必审人员，因此或签节点一旦加签也按会签口径统计，否则一人办结即绕过加签人。
     */
    private boolean multiApprove(InstanceTask task, ProcessRuntimeGateway.TaskPolicy policy) {
        return policy.multiApprove() || hasAddedSign(task);
    }

    /** 当前引擎任务是否有加签人（加签记录含已办结的，保证阈值前后口径一致） */
    private boolean hasAddedSign(InstanceTask task) {
        return approvalRecords(task).stream().anyMatch(record -> record.getSignType() != null);
    }

    /**
     * 本次同意后是否达到会签通过阈值
     *
     * @description 当前任务尚未 markDone，通过人数需 +1 后再与阈值比较；
     * 会签（并行 / 顺序）阈值为全部审批人，或签为 1 人；有加签人时一律为全部审批人
     */
    private boolean reachThreshold(InstanceTask task, ProcessRuntimeGateway.TaskPolicy policy) {
        List<InstanceTask> records = approvalRecords(task);
        long approved = records.stream()
                .filter(record -> record.getStatus() == InstanceTask.Status.DONE
                        && record.getAction() == InstanceTask.Action.APPROVED)
                .count();
        int threshold = records.stream().anyMatch(record -> record.getSignType() != null)
                ? records.size()
                : policy.threshold(records.size());
        return approved + 1 >= threshold;
    }

    /**
     * 顺序会签：是否为当前轮到的待办
     *
     * @description 只比较同一引擎任务下的记录，避免与并行分支上的其他待办互相干扰，
     * 用于限制超时自动处理只能作用于「轮到的人」
     */
    private boolean isApproveTurn(InstanceTask task, List<InstanceTask> pendings) {
        return pendings.stream()
                .filter(item -> StringUtils.equals(item.getFlowableTaskId(), task.getFlowableTaskId()))
                .allMatch(item -> item.getId() >= task.getId());
    }

    /** 顺序会签：前序审批人尚未办理时不允许越序同意 */
    private void assertApproveOrder(InstanceTask task, ProcessRuntimeGateway.TaskPolicy policy) {
        // 加签人由业务层追加，不在引擎审批人队列里，顺序由 assertSignOrder 单独约束
        if (task.getSignType() != null
                || !ProcessRuntimeGateway.TaskPolicy.NEXT.equals(policy.taskMode())) {
            return;
        }
        boolean earlierPending = approvalRecords(task).stream()
                .anyMatch(record -> record.getSignType() == null
                        && record.getStatus() == InstanceTask.Status.PENDING
                        && record.getId() < task.getId());
        Zssert.check(!earlierPending, ResultCode.INVALID_PARAMS, "顺序会签：请等待前序审批人办理");
    }

    /**
     * 加签顺序校验：前加签人未办前本人不能先办，本人未办前后加签人不能先办。
     * <p>
     * 并行加签不做限制；前 / 后加签混用时顺序为「前加签 → 本人 → 后加签」，不会互相卡死。
     */
    private void assertSignOrder(InstanceTask task) {
        List<InstanceTask> pendings = approvalRecords(task).stream()
                .filter(record -> record.getStatus() == InstanceTask.Status.PENDING)
                .filter(record -> !Objects.equals(record.getId(), task.getId()))
                .toList();
        if (pendings.isEmpty()) {
            return;
        }
        InstanceTask.SignType signType = task.getSignType();
        if (signType != InstanceTask.SignType.BEFORE) {
            boolean beforePending = pendings.stream()
                    .anyMatch(record -> record.getSignType() == InstanceTask.SignType.BEFORE);
            Zssert.check(!beforePending, ResultCode.INVALID_PARAMS, "前加签人员尚未办理，请等待其审批");
        }
        if (signType == InstanceTask.SignType.AFTER) {
            boolean originPending = pendings.stream()
                    .anyMatch(record -> record.getSignType() != InstanceTask.SignType.AFTER);
            Zssert.check(!originPending, ResultCode.INVALID_PARAMS, "请等待原审批人办理后再审批");
        }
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
     * 办理人节点：按节点字段权限应用表单修改。
     * <p>
     * 1. 仅 EDIT / REQUIRED 字段可写，只读 / 隐藏 / 未配置字段一律忽略；
     * 2. REQUIRED 字段（本次提交值或原值）不能为空；
     * 3. 修改值合并进实例表单快照，并写入流程变量，供后续条件分支表达式使用。
     */
    private void applyFormData(InstanceTask task, InstanceService.InstanceDTO instance,
                               Map<String, Object> formData, WebOperator operator) {
        Map<String, String> permissions = runtimeGateway.formPermissions(
                instance.getFlowableDefId(), task.getNodeId());
        // 非办理人节点（未配置字段权限）：不允许修改表单
        if (permissions.isEmpty()) {
            return;
        }
        Map<String, Object> current = Optional.ofNullable(instance.getFormData())
                .map(HashMap::new)
                .orElseGet(HashMap::new);

        Map<String, Object> changed = new HashMap<>();
        if (formData != null) {
            formData.forEach((code, value) -> {
                String permission = permissions.get(code);
                if ("EDIT".equals(permission) || "REQUIRED".equals(permission)) {
                    changed.put(code, value);
                }
            });
        }

        // 必填校验：本次未提交的字段取原值
        permissions.forEach((code, permission) -> {
            if (!"REQUIRED".equals(permission)) {
                return;
            }
            Object value = changed.containsKey(code) ? changed.get(code) : current.get(code);
            Zssert.check(!isEmptyFormValue(value), ResultCode.INVALID_PARAMS,
                    "表单字段「" + code + "」为必填项");
        });

        if (changed.isEmpty()) {
            return;
        }
        current.putAll(changed);
        instanceService.updateFormData(instance.getId(), current, operator);
        runtimeGateway.setVariables(instance.getFlowableProcessInstanceId(), changed);
    }

    /** 表单值是否为空（null / 空白字符串 / 空集合 / 空对象） */
    private boolean isEmptyFormValue(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof CharSequence text) {
            return StringUtils.isBlank(text);
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        return false;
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
        records.forEach(e -> {
            InstanceService.InstanceDTO instance = instanceMap.get(e.getInstanceId());
            e.setInstance(instance);
            // 待办任务装配当前节点的表单字段权限（办理人节点才有值）
            if (instance != null && e.getStatus() == InstanceTask.Status.PENDING) {
                e.setFormPermissions(runtimeGateway.formPermissions(
                        instance.getFlowableDefId(), e.getNodeId()));
            }
        });
    }
}
