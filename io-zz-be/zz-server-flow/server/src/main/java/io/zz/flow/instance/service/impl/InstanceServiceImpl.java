package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.InstanceUpsertedPayload;
import io.zz.flow.instance.event.outer.TicketFlowEventCode;
import io.zz.flow.instance.event.outer.payload.FlowInstanceFinishedPayload;
import io.zz.flow.instance.processor.instance.InstanceProcessor;
import io.zz.flow.instance.runtime.InstanceCcSynchronizer;
import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.PersonResolver;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 流程实例（申请单）维护：查询、动作分发与运行期编排。
 * <p>
 * 发起 / 撤销等外部动作由 {@link #process(ProcessReq)} 分发到
 * {@link io.zz.flow.instance.processor.instance.InstanceProcessor}，本类只负责：
 * 1. 分页 / 列表 / 统计与审批流水装配；
 * 2. processor 与运行时补偿任务共用的内部编排（终态回填、表单回写、待办 / 抄送同步）。
 * <p>
 * 跨租户定位（取运行中实例的租户 / 按引擎实例反查租户）由定时补偿任务与事件消费端各自持有，
 * 不占用实例服务的领域方法；引擎交互、状态流转与动作参数校验都收敛在各自的 processor。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InstanceServiceImpl extends ServiceImpl<InstanceMapper, Instance> implements InstanceService {

    /** 无人节点自动通过的连续推进上限（防止配置异常的流程无限推进） */
    private static final int MAX_AUTO_ROUNDS = 5;

    private final EventProducer eventProducer;
    private final InstanceBeanConverter beanConverter;
    private final InstanceTaskMapper instanceTaskMapper;
    private final ProcessRuntimeGateway runtimeGateway;
    private final InstanceTaskSynchronizer taskSynchronizer;
    private final InstanceCcSynchronizer ccSynchronizer;
    private final PersonResolver personResolver;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public InstanceProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        InstanceProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        InstanceDTO instance = action.isLoadInstance() ? requireInstance(req.getId()) : null;
        InstanceProcessor processor = applicationContext.getBean(action.getProcessor());
        InstanceProcessor.ProcessResult result = processor.process(InstanceProcessor.ProcessContext.builder()
                .action(action)
                .instance(instance)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        // 处理器用异常表达失败；success=false 是保留给「业务失败但不算异常」的场景，统一转业务异常
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    /** 按 ID 预加载实例（动作入口统一加载，避免各 processor 重复查库）。 */
    private InstanceDTO requireInstance(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "流程实例ID不能为空");
        return list(ListReq.builder().id(id).limitSize(1).build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("流程实例不存在"));
    }

    @Override
    public void finish(Long instanceId, Instance.Status status, WebOperator operator) {
        InstanceDTO exist = one(instanceId);
        LocalDateTime endTime = LocalDateTime.now();
        // 仅「审批中」可回填终态：多个收尾入口（审批 / 运行时补偿 / 无人自动驳回）可能重复调用，
        // 加上状态条件可避免后到的 APPROVED 覆盖已确定的 REJECTED
        boolean changed = lambdaUpdate()
                .eq(Instance::getId, instanceId)
                .eq(Instance::getStatus, Instance.Status.RUNNING)
                .set(Instance::getStatus, status)
                .set(Instance::getEndTime, endTime)
                .set(Instance::getModifier, operator.getOperatorName())
                .set(Instance::getModifierId, operator.getOperatorId())
                .update();
        // 终态回填也是一次真实数据变更：与 upsert 同口径发事件，订阅方才能看到完整状态流。
        // 新值由旧值套用本次 set 的字段拼出，省一次回读；changed 为真时 exist 必然非 null
        if (changed) {
            InstanceDTO newValue = new InstanceDTO();
            if (exist != null) {
                BeanUtils.copyProperties(exist, newValue);
            }
            newValue.setStatus(status);
            newValue.setEndTime(endTime);
            newValue.setModifier(operator.getOperatorName());
            newValue.setModifierId(operator.getOperatorId());
            eventProducer.send(FlowEventCode.INSTANCE_UPSERTED,
                    InstanceUpsertedPayload.builder()
                            .newValue(newValue)
                            .oldValue(exist)
                            .build());
            // 对外通知：流程实例终态（APPROVED/REJECTED/CANCELLED）广播给订阅方（如 ticket-server），
            // 由其回写业务单据状态。LOCAL 模式不跨 JVM，仅作占位；MQ 模式才真正投递。
            eventProducer.send(TicketFlowEventCode.FLOW_INSTANCE_FINISHED,
                    FlowInstanceFinishedPayload.builder()
                            .instanceId(instanceId)
                            .status(status.name())
                            .build());
        }
    }

    /** 单实例回查：走 getById（同样受租户隔离拦截），比 list+QueryWrapper 更轻。 */
    private InstanceDTO one(Long instanceId) {
        Instance entity = getById(instanceId);
        return entity == null ? null : beanConverter.fromInstance(entity);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "更新请求不能为空");
        Instance instance = req.getInstance();
        Zssert.checkNonNull(instance, "流程实例不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：统一走 getById 口径（租户隔离 + DTO 装配），与 finish / 写后重读一致
        InstanceDTO exist = Optional.ofNullable(instance.getId())
                .map(this::one)
                .orElse(null);
        if (instance.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "流程实例不存在");
        }

        WebOperator operator = req.getOperator();
        boolean isChanged;
        if (exist == null) {
            // 新建：申请单号 / 标题 / 模板 / 状态属于必填业务上下文，避免落下半成品实例；
            // 引擎流程实例ID仍由发起动作在启动 Flowable 后回填
            Zssert.checkStringNotEmpty(instance.getCode(), "申请单号不能为空");
            Zssert.checkStringNotEmpty(instance.getTitle(), "申请标题不能为空");
            Zssert.checkNonNull(instance.getTemplateId(), "流程模板ID不能为空");
            Zssert.checkNonNull(instance.getStatus(), "实例状态不能为空");
            instance.setCreator(operator.getOperatorName());
            instance.setCreatorId(operator.getOperatorId());
            instance.setModifier(operator.getOperatorName());
            instance.setModifierId(operator.getOperatorId());
            if (instance.getOrgId() == null) {
                instance.setOrgId(operator.getOperatorOrgId());
                instance.setOrgName(operator.getOperatorOrgName());
            }
            if (instance.getApplicantPersonId() == null) {
                instance.setApplicantPersonId(personResolver.requirePersonId(operator, "操作人无人员信息"));
                instance.setApplicantPersonName(operator.getOperatorName());
            }
            if (instance.getStartTime() == null) {
                instance.setStartTime(LocalDateTime.now());
            }
            isChanged = save(instance);
        } else {
            // 局部更新：先判断除 id 外是否有非 null 字段，再补修改人，避免只有 id 时生成非法 SQL；
            // updateById 默认忽略 null，只落本次传入的字段（表单回写不会冲掉模板快照 / 状态）
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(instance, "id");
            instance.setModifier(operator.getOperatorName());
            instance.setModifierId(operator.getOperatorId());
            isChanged = nonNullContent && updateById(instance);
        }

        InstanceDTO upserted = beanConverter.fromInstance(getById(instance.getId()));
        // 只在实际写入时发事件；事件默认走 TransactionUtils.afterCommit，事务回滚不会误发
        if (isChanged) {
            eventProducer.send(FlowEventCode.INSTANCE_UPSERTED,
                    InstanceUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder().instance(upserted).build();
    }

    @Override
    public void syncTasks(Instance instance, WebOperator operator) {
        Long instanceId = instance.getId();
        // 「审批人为空 → 自动通过」会推进流程到新的节点，可能又是无人节点，循环同步直到稳定。
        // 连续两轮都未实际新增待办却仍判定 PROGRESSED（异常配置 / 并发已被他人推进）即停止，
        // 避免空转反复打引擎查询
        int noInsertRounds = 0;
        for (int round = 0; round < MAX_AUTO_ROUNDS; round++) {
            boolean inserted = taskSynchronizer.syncPendingTasks(instance, operator);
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
            if (inserted) {
                noInsertRounds = 0;
            } else if (++noInsertRounds >= 2) {
                log.warn("[flow] 实例 {} 无人节点未实际推进，停止自动同步", instanceId);
                return;
            }
        }
        log.warn("[flow] 实例 {} 无人节点自动通过连续推进超过 {} 轮，停止同步", instanceId, MAX_AUTO_ROUNDS);
    }

    @Override
    public void reconcileTasks(Instance instance, WebOperator operator) {
        taskSynchronizer.reconcilePendingAssignees(instance, operator);
    }

    @Override
    public void syncCcs(Instance instance, WebOperator operator) {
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
     * 审批流水按实例批量查询后分组挂到 DTO：一次 {@code in(instanceIds)} 取回全部，
     * 内存按 instanceId 分组挂载，避免逐实例 N+1 查询（原来每页 10~20 条实例即 10~20 次 SQL）。
     */
    private void assemble(List<InstanceDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedTasks())) {
            return;
        }
        List<Long> instanceIds = records.stream().map(InstanceDTO::getId).toList();
        Map<Long, List<InstanceTask>> tasksByInstance = instanceTaskMapper.selectList(
                        Wrappers.<InstanceTask>lambdaQuery()
                                .in(InstanceTask::getInstanceId, instanceIds)
                                .orderByAsc(InstanceTask::getId))
                .stream()
                .collect(Collectors.groupingBy(InstanceTask::getInstanceId,
                        LinkedHashMap::new, Collectors.toList()));
        for (InstanceDTO rec : records) {
            List<InstanceTask> tasks = tasksByInstance.getOrDefault(rec.getId(), List.of());
            rec.setTasks(tasks.stream()
                    .map(beanConverter::fromInstanceTask)
                    .collect(Collectors.toList()));
        }
    }
}
