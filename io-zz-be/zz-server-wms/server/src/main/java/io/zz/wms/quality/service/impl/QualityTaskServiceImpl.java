package io.zz.wms.quality.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.StockFreezeService;
import io.zz.wms.quality.dao.QualityDispositionMapper;
import io.zz.wms.quality.dao.QualityInspectionMapper;
import io.zz.wms.quality.dao.QualityTaskMapper;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityInspection;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.QualityResult;
import io.zz.wms.quality.domain.QualityTask.TaskStatus;
import io.zz.wms.quality.event.inner.QualityEventCode;
import io.zz.wms.quality.processor.QualityProcessor;
import io.zz.wms.quality.service.BeanConverter;
import io.zz.wms.quality.service.QualityTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 质检任务服务：任务 CRUD + 统一动作分发；判定与库存编排在 {@link QualityProcessor} 中，
 * 冻结 / 解冻统一回调 core 的 StockService，不在质检侧直接改 LPN。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QualityTaskServiceImpl extends ServiceImpl<QualityTaskMapper, QualityTask> implements QualityTaskService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Set<String> NULLABLE_FIELDS = Set.of("lpnId", "lpnCode", "remark");

    private final BeanConverter beanConverter;
    private final WarehouseMapper warehouseMapper;
    private final LpnMapper lpnMapper;
    private final QualityInspectionMapper qualityInspectionMapper;
    private final QualityDispositionMapper qualityDispositionMapper;
    private final StockFreezeService stockFreezeService;
    private final StockRecordMapper stockRecordMapper;
    private final SeqnoClient seqnoClient;
    private final EventProducer eventProducer;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        QualityTask task = req.getTask();
        Zssert.checkNonNull(task, "质检任务不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        QualityTaskDTO exist = task.getId() == null ? null : requireTask(task.getId());
        boolean isChanged;
        if (exist == null) {
            Zssert.checkNonNull(task.getSourceType(), ResultCode.INVALID_PARAMS, "质检来源不能为空");
            Zssert.checkNonNull(task.getWarehouseId(), ResultCode.INVALID_PARAMS, "质检仓库不能为空");
            Zssert.check(task.getCheckQty() != null && task.getCheckQty().compareTo(ZERO) > 0,
                    ResultCode.INVALID_PARAMS, "待检数量必须大于 0");
            if (task.getSourceType() == QualityTask.SourceType.IN_STOCK) {
                Zssert.checkNonNull(task.getLpnId(), ResultCode.INVALID_PARAMS, "在库抽检任务必须绑定 LPN");
            }
            fillWarehouse(task);
            fillLpn(task);
            Zssert.checkNonNull(task.getSkuId(), ResultCode.INVALID_PARAMS, "质检 SKU 不能为空");
            if (StringUtils.isBlank(task.getCode())) {
                task.setCode(seqnoClient.next(QualityTask.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<QualityTask>lambdaQuery()
                            .eq(QualityTask::getCode, task.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "质检任务号[{}]已存在", task.getCode());
            task.setResult(QualityResult.PENDING);
            task.setStatus(TaskStatus.PENDING);
            task.setCloseType(null);
            task.setRound(0);
            task.setFreezeId(null);
            task.setInspectorId(null);
            task.setInspector("");
            task.setInspectTime(null);
            task.setVersion(0);
            task.setCreator(req.getOperator().getOperatorName());
            task.setCreatorId(req.getOperator().getOperatorId());
            task.setModifier(req.getOperator().getOperatorName());
            task.setModifierId(req.getOperator().getOperatorId());
            try {
                save(task);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("质检任务号[{}]已存在", task.getCode());
            }
            isChanged = true;
        } else {
            Zssert.check(exist.getStatus() == TaskStatus.PENDING, ResultCode.INVALID_PARAMS,
                    "当前状态[{}]不允许编辑质检任务", exist.getStatus());
            Zssert.check(exist.getFreezeId() == null, ResultCode.INVALID_PARAMS,
                    "已关联冻结单的质检任务不允许编辑");
            checkVersion(exist, task.getVersion());
            if (task.getWarehouseId() != null) {
                fillWarehouse(task);
            }
            if (task.getLpnId() != null) {
                fillLpn(task);
            }
            if (task.getSourceType() == QualityTask.SourceType.IN_STOCK && task.getLpnId() == null) {
                task.setLpnId(exist.getLpnId());
            }
            if (task.getSourceType() == QualityTask.SourceType.IN_STOCK) {
                Zssert.checkNonNull(task.getLpnId(), ResultCode.INVALID_PARAMS, "在库抽检任务必须绑定 LPN");
            }

            task.setCode(exist.getCode());
            task.setResult(QualityResult.PENDING);
            task.setStatus(TaskStatus.PENDING);
            task.setCloseType(null);
            task.setRound(0);
            task.setFreezeId(null);
            task.setInspectorId(exist.getInspectorId());
            task.setInspector(exist.getInspector());
            task.setInspectTime(exist.getInspectTime());
            task.setModifier(req.getOperator().getOperatorName());
            task.setModifierId(req.getOperator().getOperatorId());

            boolean nonNullContent = MybatisPlusHelper.nonNullContent(task, "id", "version");
            List<String> nullFields = Optional.ofNullable(req.getUpdateNullFields()).orElse(List.of());
            boolean nullPayload = !nullFields.isEmpty();
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<QualityTask>lambdaUpdate()
                        .eq(QualityTask::getId, exist.getId())
                        .eq(QualityTask::getVersion, exist.getVersion())
                        .set(QualityTask::getVersion, exist.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "质检任务已被他人修改，请刷新后重试");
            }
            task.setVersion(null);
            isChanged = nonNullContent && updateById(task);
            if (nullPayload) {
                UpdateWrapper<QualityTask> nullUpdater = Wrappers.<QualityTask>update().eq("id", task.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(QualityTask.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        QualityTaskDTO upserted = requireTask(task.getId());
        if (isChanged) {
            eventProducer.send(QualityEventCode.QUALITY_TASK_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.QUALITY_TASK.name())
                    .refId(upserted.getId())
                    .newValue(upserted)
                    .oldValue(exist)
                    .operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().task(upserted).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public QualityProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        QualityProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        QualityTaskDTO task = requireTask(req.getTaskId());
        QualityProcessor processor = applicationContext.getBean(action.getProcessor());
        QualityProcessor.ProcessResult result = processor.process(QualityProcessor.ProcessContext.builder()
                .action(action)
                .task(task)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    @Override
    public IPage<QualityTaskDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<QualityTaskDTO> result = page(PageConverter.toMybatis(req, QualityTask.class), req.toQueryWrapper())
                .convert(beanConverter::fromQualityTask);
        assemble(result.getRecords(), req);
        return result;
    }

    @Override
    public List<QualityTaskDTO> list(ListReq req) {
        QueryWrapper<QualityTask> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<QualityTaskDTO> records = list(wrapper).stream()
                .map(beanConverter::fromQualityTask)
                .toList();
        assemble(records, req);
        return records;
    }

    private void fillWarehouse(QualityTask task) {
        Warehouse warehouse = warehouseMapper.selectById(task.getWarehouseId());
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        task.setWarehouseName(warehouse.getName());
    }

    private void fillLpn(QualityTask task) {
        Lpn lpn = lpnMapper.selectById(task.getLpnId());
        Zssert.checkNonNull(lpn, ResultCode.ENTITY_NOT_FOUND, "LPN 不存在");
        if (task.getWarehouseId() != null) {
            Zssert.check(Objects.equals(lpn.getWarehouseId(), task.getWarehouseId()),
                    ResultCode.INVALID_PARAMS, "LPN 与质检任务不属于同一仓库");
        }
        task.setLpnCode(lpn.getCode());
        if (task.getSkuId() == null) {
            task.setSkuId(lpn.getSkuId());
            task.setSkuCode(lpn.getSkuCode());
            task.setSkuName(lpn.getSkuName());
        } else {
            Zssert.check(Objects.equals(lpn.getSkuId(), task.getSkuId()),
                    ResultCode.INVALID_PARAMS, "LPN 与质检任务 SKU 不一致");
            if (StringUtils.isBlank(task.getSkuCode())) {
                task.setSkuCode(lpn.getSkuCode());
            }
            if (StringUtils.isBlank(task.getSkuName())) {
                task.setSkuName(lpn.getSkuName());
            }
        }
    }

    private QualityTaskDTO requireTask(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "质检任务 id 不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("质检任务不存在"));
    }

    private void checkVersion(QualityTask task, Integer expected) {
        Zssert.checkNonNull(expected, ResultCode.INVALID_PARAMS,
                "更新质检任务必须携带version（列表/详情返回的版本号）");
        Zssert.check(Objects.equals(task.getVersion(), expected), ResultCode.INVALID_PARAMS,
                "质检任务已被他人修改，请刷新后重试");
    }

    private void assemble(List<QualityTaskDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (BooleanUtils.isTrue(req.getNeedFreeze())) {
            Set<Long> freezeIds = records.stream().map(QualityTask::getFreezeId)
                    .filter(Objects::nonNull).collect(Collectors.toSet());
            Map<Long, StockFreezeService.StockFreezeDTO> freezes = freezeIds.isEmpty() ? Map.of()
                    : stockFreezeService.list(StockFreezeService.ListReq.builder().ids(freezeIds).build())
                    .stream().collect(Collectors.toMap(StockFreezeService.StockFreezeDTO::getId, e -> e));
            records.forEach(e -> e.setFreeze(e.getFreezeId() == null ? null : freezes.get(e.getFreezeId())));
        }
        if (BooleanUtils.isTrue(req.getNeedRecords())) {
            Set<Long> taskIds = records.stream().map(QualityTask::getId).collect(Collectors.toSet());
            Map<Long, List<StockRecord>> recordsByTask = stockRecordMapper.selectList(
                            Wrappers.<StockRecord>lambdaQuery()
                                    .eq(StockRecord::getSourceType, SourceType.QUALITY_TASK)
                                    .in(StockRecord::getSourceId, taskIds)
                                    .orderByAsc(StockRecord::getId)
                                    .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(StockRecord::getSourceId));
            records.forEach(e -> e.setStockRecords(recordsByTask.get(e.getId()) == null
                    ? new ArrayList<>() : recordsByTask.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedInspections())) {
            Set<Long> taskIds = records.stream().map(QualityTask::getId).collect(Collectors.toSet());
            Map<Long, List<QualityInspection>> byTask = qualityInspectionMapper.selectList(
                            Wrappers.<QualityInspection>lambdaQuery()
                                    .in(QualityInspection::getTaskId, taskIds)
                                    .orderByAsc(QualityInspection::getRound)
                                    .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(QualityInspection::getTaskId));
            records.forEach(e -> e.setInspections(byTask.get(e.getId()) == null
                    ? new ArrayList<>() : byTask.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedDispositions())) {
            Set<Long> taskIds = records.stream().map(QualityTask::getId).collect(Collectors.toSet());
            Map<Long, List<QualityDisposition>> byTask = qualityDispositionMapper.selectList(
                            Wrappers.<QualityDisposition>lambdaQuery()
                                    .in(QualityDisposition::getTaskId, taskIds)
                                    .orderByAsc(QualityDisposition::getId)
                                    .last("limit 10000"))
                    .stream().collect(Collectors.groupingBy(QualityDisposition::getTaskId));
            records.forEach(e -> e.setDispositions(byTask.get(e.getId()) == null
                    ? new ArrayList<>() : byTask.get(e.getId())));
        }
    }
}
