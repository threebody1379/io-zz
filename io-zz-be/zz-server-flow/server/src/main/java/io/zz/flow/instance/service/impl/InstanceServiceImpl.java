package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.flow.instance.runtime.InstanceCcSynchronizer;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.template.entity.Template;
import io.zz.flow.template.service.TemplateService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.engine.runtime.ProcessInstance;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 流程实例（申请单）维护：发起、查询、撤销。
 * <p>
 * 写入约束：
 * 1. 发起要求模板已启用、已发布（flowableDefId 存在）且非“只能系统发起”；
 * 2. 申请单号由系统生成（租户内唯一），作为 Flowable 业务键（businessKey）；
 * 3. 表单数据快照落库，并原样作为流程变量启动实例（条件分支表达式依赖）；
 * 4. 撤销仅发起人本人、审批中的实例可操作，终止引擎实例并取消全部待办。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstanceServiceImpl extends ServiceImpl<InstanceMapper, Instance> implements InstanceService {

    /** 无人节点自动通过的连续推进上限（防止配置异常的流程无限推进） */
    private static final int MAX_AUTO_ROUNDS = 5;

    private final InstanceBeanConverter beanConverter;
    private final InstanceTaskMapper instanceTaskMapper;
    private final TemplateService templateService;
    private final ProcessRuntimeGateway runtimeGateway;
    private final InstanceTaskSynchronizer taskSynchronizer;
    private final InstanceCcSynchronizer ccSynchronizer;

    @Override
    public List<TemplateService.TemplateDTO> startable() {
        List<TemplateService.TemplateDTO> templates = templateService.list(TemplateService.ListReq.builder()
                .status(Template.Status.ENABLED)
                .limitSize(200)
                .build());
        return templates.stream()
                // 未发布（设计后未部署）的流程无法启动
                .filter(e -> StringUtils.isNotBlank(e.getFlowableDefId()))
                // 只能系统发起的流程不暴露给用户手动发起
                .filter(e -> !e.getFeatures().contains(Template.Feature.SYSTEM_ONLY))
                .sorted(Comparator.comparingInt(
                        (TemplateService.TemplateDTO e) -> e.getPriority() == null ? 0 : e.getPriority())
                        .thenComparing(Template::getId, Comparator.reverseOrder()))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public StartDTO start(StartReq req) {
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(req.getOperator().getOperatorId(), "请先登录后再发起流程");
        Zssert.checkNonNull(req.getTemplateId(), "流程ID不能为空");
        Zssert.checkStringNotEmpty(req.getTitle(), "申请标题不能为空");
        WebOperator operator = req.getOperator();

        TemplateService.TemplateDTO template = templateService.list(TemplateService.ListReq.builder()
                        .id(req.getTemplateId()).build())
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
                .title(req.getTitle())
                .templateId(template.getId())
                .templateCode(StringUtils.defaultString(template.getCode()))
                .templateName(StringUtils.defaultString(template.getName()))
                .formId(template.getFormId())
                .flowableDefId(template.getFlowableDefId())
                .formData(req.getFormData())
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
        save(instance);

        // 启动流程实例：按模板当前 flowableDefId（指定版本）启动，表单数据作为流程变量
        ProcessInstance processInstance = runtimeGateway.start(
                template.getFlowableDefId(), code, operator.getOperatorId(), req.getFormData());
        // 回填引擎流程实例ID（save 时尚未启动，靠 DB 默认值兜底，这里显式更新）
        lambdaUpdate()
                .eq(Instance::getId, instance.getId())
                .set(Instance::getFlowableProcessInstanceId, processInstance.getId())
                .update();
        instance.setFlowableProcessInstanceId(processInstance.getId());

        // 同步首个节点的待办记录与已流经抄送节点的抄送记录
        syncTasks(instance.getId(), operator);
        syncCcs(instance.getId(), operator);
        // 无人工节点（流程直达结束）：区分「自动驳回」终止与正常走完
        if (!runtimeGateway.isAlive(instance.getFlowableProcessInstanceId())) {
            finish(instance.getId(),
                    runtimeGateway.isAutoRefused(instance.getFlowableProcessInstanceId())
                            ? Instance.Status.REJECTED : Instance.Status.APPROVED,
                    operator);
        }

        InstanceDTO started = list(ListReq.builder().id(instance.getId()).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return StartDTO.builder().instance(started).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public CancelDTO cancel(CancelReq req) {
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(req.getOperator().getOperatorId(), "请先登录后再操作");
        Zssert.checkNonNull(req.getId(), "流程实例ID不能为空");

        Instance instance = Optional.ofNullable(getById(req.getId()))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        // 仅发起人本人可撤销
        Zssert.check(Objects.equals(instance.getApplicantId(), req.getOperator().getOperatorId()),
                ResultCode.INVALID_PARAMS, "只有发起人可以撤销该申请");
        Zssert.check(instance.getStatus() == Instance.Status.RUNNING,
                ResultCode.INVALID_PARAMS, "流程已结束，不能撤销");

        // 终止引擎实例（级联删除运行时任务），并取消本实例全部待办
        runtimeGateway.deleteProcessInstance(instance.getFlowableProcessInstanceId(), "发起人撤销");
        taskSynchronizer.cancelPending(instance.getId(), null, req.getOperator());
        finish(req.getId(), Instance.Status.CANCELLED, req.getOperator());

        InstanceDTO cancelled = list(ListReq.builder().id(req.getId()).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return CancelDTO.builder().instance(cancelled).build();
    }

    @Override
    public List<Long> runningTenantIds() {
        // 定时补偿在无租户上下文的线程执行，必须跨租户取「有审批中实例」的租户，否则只能查到 tenant_id = -1
        return CrossTenantQuery.call(() -> baseMapper.selectList(new QueryWrapper<Instance>()
                        .select("DISTINCT tenant_id")
                        .eq("status", Instance.Status.RUNNING.name()))
                .stream()
                .map(Instance::getTenantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
    }

    @Override
    public Long tenantIdOfProcessInstance(String flowableProcessInstanceId) {
        if (StringUtils.isBlank(flowableProcessInstanceId)) {
            return null;
        }
        return CrossTenantQuery.call(() -> baseMapper.selectList(new QueryWrapper<Instance>()
                        .select("tenant_id")
                        .eq("flowable_process_instance_id", flowableProcessInstanceId)
                        .last("limit 1"))
                .stream()
                .map(Instance::getTenantId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null));
    }

    @Override
    public void finish(Long instanceId, Instance.Status status, WebOperator operator) {
        // 仅「审批中」可回填终态：多个收尾入口（审批 / 运行时补偿 / 无人自动驳回）可能重复调用，
        // 加上状态条件可避免后到的 APPROVED 覆盖已确定的 REJECTED
        lambdaUpdate()
                .eq(Instance::getId, instanceId)
                .eq(Instance::getStatus, Instance.Status.RUNNING)
                .set(Instance::getStatus, status)
                .set(Instance::getEndTime, LocalDateTime.now())
                .set(Instance::getModifier, operator.getOperatorName())
                .set(Instance::getModifierId, operator.getOperatorId())
                .update();
    }

    @Override
    public void updateFormData(Long instanceId, Map<String, Object> formData, WebOperator operator) {
        lambdaUpdate()
                .eq(Instance::getId, instanceId)
                .set(Instance::getFormData, formData)
                .set(Instance::getModifier, operator.getOperatorName())
                .set(Instance::getModifierId, operator.getOperatorId())
                .update();
    }

    @Override
    public void syncTasks(Long instanceId, WebOperator operator) {
        Instance instance = Optional.ofNullable(getById(instanceId))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        // 「审批人为空 → 自动通过」会推进流程到新的节点，可能又是无人节点，循环同步直到稳定
        for (int round = 0; round < MAX_AUTO_ROUNDS; round++) {
            taskSynchronizer.syncPendingTasks(instance, operator);
            InstanceTaskSynchronizer.NoUserOutcome outcome = taskSynchronizer.applyNoUserPolicy(instance, operator);
            if (outcome == InstanceTaskSynchronizer.NoUserOutcome.REFUSED) {
                // 无人节点按策略驳回：引擎实例已终止，这里回填终态并取消其余待办
                taskSynchronizer.cancelPending(instanceId, null, operator);
                finish(instanceId, Instance.Status.REJECTED, operator);
                return;
            }
            if (outcome != InstanceTaskSynchronizer.NoUserOutcome.PROGRESSED) {
                return;
            }
        }
        log.warn("[flow] 实例 {} 无人节点自动通过连续推进超过 {} 轮，停止同步", instanceId, MAX_AUTO_ROUNDS);
    }

    @Override
    public void reconcileTasks(Long instanceId, WebOperator operator) {
        Instance instance = Optional.ofNullable(getById(instanceId))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        taskSynchronizer.reconcilePendingAssignees(instance, operator);
    }

    @Override
    public void syncCcs(Long instanceId, WebOperator operator) {
        Instance instance = Optional.ofNullable(getById(instanceId))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        ccSynchronizer.syncCcRecords(instance, operator);
    }

    @Override
    public IPage<InstanceDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Instance> wrapper = req.toQueryWrapper();
        IPage<Instance> page = page(PageConverter.toMybatis(req, Instance.class), wrapper);
        IPage<InstanceDTO> res = page.convert(beanConverter::fromInstance);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<InstanceDTO> list(ListReq req) {
        QueryWrapper<Instance> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<InstanceDTO> list = list(wrapper).stream()
                .map(beanConverter::fromInstance)
                .collect(Collectors.toList());
        assemble(list, req);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Instance.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 审批流水一次性批量查（limit 10000），按实例分组挂到 DTO。
     */
    private void assemble(List<InstanceDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedTasks())) {
            return;
        }
        Set<Long> instanceIds = records.stream().map(Instance::getId).collect(Collectors.toSet());
        Map<Long, List<InstanceTask>> tasksMap = instanceTaskMapper.selectList(Wrappers.<InstanceTask>lambdaQuery()
                        .in(InstanceTask::getInstanceId, instanceIds)
                        .last("limit 10000")
                        .orderByAsc(InstanceTask::getId))
                .stream()
                .collect(Collectors.groupingBy(InstanceTask::getInstanceId));
        records.forEach(e -> e.setTasks(tasksMap.getOrDefault(e.getId(), List.of()).stream()
                .map(beanConverter::fromInstanceTask)
                .collect(Collectors.toList())));
    }
}
