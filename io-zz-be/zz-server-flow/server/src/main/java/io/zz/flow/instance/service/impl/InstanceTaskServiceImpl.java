package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.InstanceTaskUpsertedPayload;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 审批任务（办理记录）维护：查询、动作分发与关联数据装配。
 * <p>
 * 办理 / 转交 / 委托 / 加签 / 超时处理等动作由 {@link #process(ProcessReq)} 分发到
 * {@link io.zz.flow.instance.processor.task.InstanceTaskProcessor}；本类只保留：
 * 1. 分页 / 列表 / 统计与「我的待办」OR 条件；
 * 2. 实例摘要与表单字段权限的批量装配；
 * 3. 动作入口的待办预加载与事务边界；
 * 4. 任务表统一写入口 {@link #upsert(UpsertReq)}（processor 与运行时同步器共用，写入后发事件）。
 * <p>
 * 会签阈值、加签顺序、字段权限等审批口径统一放在 processor 基类，新增动作不需要改本类。
 */
@Service
@RequiredArgsConstructor
public class InstanceTaskServiceImpl extends ServiceImpl<InstanceTaskMapper, InstanceTask>
        implements InstanceTaskService {

    private final EventProducer eventProducer;
    private final InstanceBeanConverter beanConverter;
    private final InstanceService instanceService;
    private final ProcessRuntimeGateway runtimeGateway;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public InstanceTaskProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        InstanceTaskProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        InstanceTaskDTO task = action.isLoadTask() ? requireTask(req.getId()) : null;
        InstanceTaskProcessor processor = applicationContext.getBean(action.getProcessor());
        InstanceTaskProcessor.ProcessResult result = processor.process(InstanceTaskProcessor.ProcessContext.builder()
                .action(action)
                .task(task)
                .instanceId(req.getInstanceId())
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        // 处理器用异常表达失败；success=false 是保留给「业务失败但不算异常」的场景，统一转业务异常
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    /** 按 ID 预加载待办（动作入口统一加载，避免各 processor 重复查库）。 */
    private InstanceTaskDTO requireTask(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "审批任务ID不能为空");
        return Optional.ofNullable(taskOf(id))
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("审批任务不存在"));
    }

    /** 按 ID 查任务 DTO（查不到返回 null，供 upsert 取旧值 / 回查）。 */
    private InstanceTaskDTO taskOf(Long id) {
        if (id == null) {
            return null;
        }
        return list(ListReq.builder().id(id).limitSize(1).build())
                .stream().findFirst()
                .orElse(null);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "更新请求不能为空");
        InstanceTask task = req.getTask();
        Zssert.checkNonNull(task, "审批任务不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：走 list 而不是 getById，与查询口径（租户隔离 + DTO 装配）保持一致
        InstanceTaskDTO exist = taskOf(task.getId());
        if (task.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "审批任务不存在");
        }

        WebOperator operator = req.getOperator();
        boolean isChanged;
        if (exist == null) {
            // 新建：实例与状态是必填业务上下文，避免落下半成品待办；创建 / 修改人由服务补齐
            Zssert.checkNonNull(task.getInstanceId(), "流程实例ID不能为空");
            Zssert.checkNonNull(task.getStatus(), "任务状态不能为空");
            task.setCreator(operator.getOperatorName());
            task.setCreatorId(operator.getOperatorId());
            task.setModifier(operator.getOperatorName());
            task.setModifierId(operator.getOperatorId());
            isChanged = save(task);
        } else if (req.getPatch() != null) {
            // 带 CAS 条件 / 显式置空的局部更新：patch 声明 set 与附加条件，服务统一补 id 与修改人；
            // 条件未命中时 update 返回 0，既不写库也不发事件
            LambdaUpdateWrapper<InstanceTask> wrapper = Wrappers.<InstanceTask>lambdaUpdate()
                    .eq(InstanceTask::getId, task.getId());
            req.getPatch().accept(wrapper);
            wrapper.set(InstanceTask::getModifier, operator.getOperatorName())
                    .set(InstanceTask::getModifierId, operator.getOperatorId());
            isChanged = update(wrapper);
        } else {
            // 标准局部更新：先判断除 id 外是否有非 null 字段，再补修改人，避免只有 id 时生成非法 SQL；
            // updateById 忽略 null，只落本次传入的字段
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(task, "id");
            task.setModifier(operator.getOperatorName());
            task.setModifierId(operator.getOperatorId());
            isChanged = nonNullContent && updateById(task);
        }

        InstanceTaskDTO upserted = requireTask(task.getId());
        if (isChanged) {
            eventProducer.send(FlowEventCode.INSTANCE_TASK_UPSERTED,
                    InstanceTaskUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder().task(upserted).changed(isChanged).build();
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
        wrapper.nested(w -> w.eq("assignee_id", req.getAssigneePersonId()).or().isNull("assignee_id"));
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
