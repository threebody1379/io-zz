package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.instance.dao.InstanceTaskMapper;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceService;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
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
 * 3. 动作入口的待办预加载与事务边界。
 * <p>
 * 会签阈值、加签顺序、字段权限等审批口径统一放在 processor 基类，新增动作不需要改本类。
 */
@Service
@RequiredArgsConstructor
public class InstanceTaskServiceImpl extends ServiceImpl<InstanceTaskMapper, InstanceTask>
        implements InstanceTaskService {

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
        return list(ListReq.builder().id(id).limitSize(1).build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("审批任务不存在"));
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
