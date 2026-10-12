package io.zz.support.dao.support.utils;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.google.common.base.Preconditions;
import io.zz.support.dao.support.mysql.MybatisPlusConverterUtils;
import io.zz.support.dao.support.wrapper.SimpleWrapperConverter;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.cglib.beans.BeanMap;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.CollectionUtils;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 提供修复数据的工具类, 支持mysql. 修复方式为通过指定起始id批量查询并修复
 *
 * @param mapper                {@link BaseMapper}对象
 * @param clz                   实体类
 * @param updater               用于更新数据库中查询出来的记录
 * @param queryWrapper          可选. 查询数据库时指定的查询条件. 注意因为需要clone该wrapper, 要求其中的查询参数是serializable的，否则可能出错
 * @param selectFields          可选. 查询数据库时指定返回的字段
 * @param breaker               可选. 修复下一批次数据时检查breaker是否需要提前终止修复
 * @param transactionTemplate   可选. 当指定transactionTemplate时，将在事务中修复每批次数据
 */
@Slf4j
public class RepairDataHelper<T> {

    private RepositoryWrapper<T> repositoryWrapper;
    private Function<List<T>, List<T>> updater;
    private Supplier<Boolean> breaker;
    private TransactionTemplate transactionTemplate;

    @Builder
    public RepairDataHelper(BaseMapper<T> mapper, Class<T> clz, Function<List<T>, List<T>> updater,
                            QueryWrapper<T> queryWrapper, Set<String> selectFields, Supplier<Boolean> breaker,
                            TransactionTemplate transactionTemplate) {
        Preconditions.checkArgument(mapper != null, "mapper不能为空");
        Preconditions.checkArgument(clz != null, "clz不能为空");
        Preconditions.checkArgument(updater != null, "updater不能为空");

        if (queryWrapper == null) {
            queryWrapper = Wrappers.query();
        }
        repositoryWrapper = new MysqlRepositoryWrapper(mapper, clz, queryWrapper, selectFields);
        this.updater = updater;
        this.breaker = breaker;
        this.transactionTemplate = transactionTemplate;

        log.info("---Repair Data Helper--- created with repository: {}, queryWrapper: {}, selectFields: {}",
                mapper, queryWrapper, selectFields);
    }

    /**
     * 执行数据修复
     *
     * @param req startId 从指定的起始id开始修复数据. 默认从第一条记录开始
     *            batchSize 一个批次处理的数据量. 默认一个批次仅处理20条数据
     *            limit 必填项, 限制处理数据总条数.
     *            onlyPrint true表示仅打印需要修复的数据, 不做修复动作. 默认不执行修复动作
     * @return 总的修复记录数
     */
    public int repair(RepairReq req) {
        req = Optional.ofNullable(req).orElse(RepairReq.DEFAULT);
        Preconditions.checkArgument(req.getBatchSize() > 0, "batchCount必须大于0");
        Preconditions.checkArgument(req.getLimit() > 0, "limit必须大于0");

        log.info("---Repair Data Helper--- repair with req: {}", req);

        int batchIndex = 0;
        int totalProcessed = 0;
        int totalRepaired = 0;
        Serializable startId = req.getStartId();

        while (totalProcessed < req.getLimit()) {
            boolean breakOut = breaker != null && BooleanUtils.isTrue(breaker.get());
            if (breakOut) {
                log.info("[{}]---Repair Data Helper--- break out, startId: {}", batchIndex, startId);
                break;
            }

            log.info("[{}]---Repair Data Helper--- start process, startId: {}", batchIndex, startId);
            int batchSize = Math.min(req.getBatchSize(), req.getLimit() - totalProcessed);
            BatchRepairReq batchRepairReq = BatchRepairReq.builder()
                    .batchIndex(batchIndex)
                    .batchSize(batchSize)
                    .startId(startId)
                    .onlyPrint(req.getOnlyPrint())
                    .build();
            BatchRepairResult batchRepairResult = Optional.ofNullable(transactionTemplate)
                    .map(t -> t.execute(s -> batchRepair(batchRepairReq)))
                    .orElseGet(() -> batchRepair(batchRepairReq));
            if (batchRepairResult.isBreakOut()) {
                break;
            }
            totalProcessed += batchRepairResult.getProcessedCount();
            totalRepaired += batchRepairResult.getRepairedCount();
            startId = batchRepairResult.getNextId();
            batchIndex += 1;
        }

        log.info("---Repair Data Helper--- repair finished, req: {}, processed: {}, repaired: {}, ignored: {}",
                req, totalProcessed, totalRepaired, totalProcessed - totalRepaired);

        return totalRepaired;
    }

    private BatchRepairResult batchRepair(BatchRepairReq req) {
        int batchIndex = req.getBatchIndex();
        int batchSize = req.getBatchSize();
        Serializable startId = req.getStartId();
        boolean onlyPrint = req.isOnlyPrint();
        boolean includeStartId = batchIndex == 0;

        List<T> selectedRecords = repositoryWrapper.selectByStartId(startId, batchSize, includeStartId);
        log.info("[{}]---Repair Data Helper--- selected records count: {}", batchIndex, selectedRecords.size());

        if (CollectionUtils.isEmpty(selectedRecords)) {
            return BatchRepairResult.builder().breakOut(true).build();
        }

        List<T> updateRecords = updater.apply(selectedRecords);
        log.info("[{}]---Repair Data Helper--- update records count: {}", batchIndex, updateRecords.size());

        List<Object> updateIds = updateRecords.stream()
                .map(r -> getIdValue(r, repositoryWrapper.getIdFieldName()))
                .collect(Collectors.toList());

        int updatedCount = 0;
        if (onlyPrint || CollectionUtils.isEmpty(updateIds)) {
            log.info("[{}]---Repair Data Helper--- to be updated ids: {}", batchIndex, updateIds);
        } else {
            if (needBatchUpdate(updateRecords)) {
                updatedCount = repositoryWrapper.batchUpdate(updateRecords);
            } else {
                // 所有待更新的数据都是相同的，可以通过条件更新一次性更新
                updatedCount = repositoryWrapper.updateByIds(updateRecords.get(0), updateIds);
            }

            log.info("[{}]---Repair Data Helper--- updated records count: {}", batchIndex, updatedCount);
        }

        Serializable nextId = getIdValue(selectedRecords.get(selectedRecords.size() - 1),
                repositoryWrapper.getIdFieldName());
        return BatchRepairResult.builder()
                .breakOut(false)
                .processedCount(selectedRecords.size())
                .repairedCount(updatedCount)
                .nextId(nextId)
                .build();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    private static class BatchRepairReq {
        private int batchIndex;
        private int batchSize;
        private Serializable startId;
        private boolean onlyPrint;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    private static class BatchRepairResult {
        private boolean breakOut;
        private int processedCount;
        private int repairedCount;
        private Serializable nextId;
    }

    private interface RepositoryWrapper<T> {
        String getIdFieldName();

        List<T> selectByStartId(Serializable startId, int count, boolean includeStartId);

        int updateByIds(T updateEntity, List<Object> ids);

        int batchUpdate(List<T> updateEntities);
    }

    private class MysqlRepositoryWrapper implements RepositoryWrapper<T> {
        private QueryWrapper<T> queryWrapper;
        private Set<String> selectFields;

        private BaseMapper<T> baseMapper;
        private String idFieldName;
        private String idColumnName;

        private SimpleWrapperConverter<QueryWrapper> converter;

        private MysqlRepositoryWrapper(BaseMapper<T> baseMapper, Class<T> entityClass,
                                       QueryWrapper<T> queryWrapper, Set<String> selectFields) {
            try {
                TableInfo tableInfo = TableInfoHelper.getTableInfo(entityClass);
                idFieldName = tableInfo.getKeyProperty();
                idColumnName = tableInfo.getKeyColumn();
                converter = MybatisPlusConverterUtils.getWrapperConverter(entityClass);
            } catch (Exception e) {
            }
            Preconditions.checkArgument(baseMapper != null, "repository找不到baseMapper");
            Preconditions.checkArgument(entityClass != null, "repository找不到entityClass");
            Preconditions.checkArgument(idFieldName != null, "repository找不到idFieldName");
            Preconditions.checkArgument(idColumnName != null, "repository找不到idColumnName");
            Preconditions.checkArgument(converter != null, "repository找不到converter");

            this.baseMapper = baseMapper;
            this.queryWrapper = queryWrapper;
            this.selectFields = selectFields;
        }

        @Override
        public String getIdFieldName() {
            return idFieldName;
        }

        @Override
        public List<T> selectByStartId(Serializable startId, int count, boolean includeStartId) {
            // 直接操作queryWrapper将带来副作用，需要将它clone出来
            QueryWrapper<T> clonedWrapper = queryWrapper.clone();

            if (startId != null) {
                if (includeStartId) {
                    clonedWrapper.ge(idColumnName, startId);
                } else {
                    clonedWrapper.gt(idColumnName, startId);
                }
            }

            clonedWrapper.orderByAsc(idColumnName).last("LIMIT " + count);

            if (selectFields != null) {
                Set<String> columns = selectFields.stream()
                        .map(converter::getColumnNotNull)
                        .collect(Collectors.toSet());
                columns.add(idColumnName);
                // 注意wrapper的select()方法不支持重复调用，因此需要将所有查询字段放在一个数组里传入
                clonedWrapper.select(columns.toArray(new String[0]));
            }

            return baseMapper.selectList(clonedWrapper);
        }

        @Override
        public int updateByIds(T updateEntity, List<Object> ids) {
            UpdateWrapper<T> updateWrapper = Wrappers.<T>update().in(idColumnName, ids);
            return baseMapper.update(updateEntity, updateWrapper);
        }

        @Override
        public int batchUpdate(List<T> updateEntities) {
            return updateEntities.stream().mapToInt(baseMapper::updateById).sum();
        }
    }

    private Serializable getIdValue(Object entity, String idFieldName) {
        Map<String, Object> entityFields = BeanMap.create(entity);
        Serializable value = (Serializable) entityFields.get(idFieldName);
        Preconditions.checkState(value != null, "记录的id不能为空");
        return value;
    }

    private boolean needBatchUpdate(List<T> records) {
        return records.stream()
                .map(record -> ((Map<String, Object>) BeanMap.create(record)).entrySet().stream()
                        .filter(e -> !repositoryWrapper.getIdFieldName().equals(e.getKey()))
                        .collect(Collectors.toList()))
                .distinct()
                .count() > 1;
    }

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class RepairReq {
        private String startId;
        private Integer batchSize;
        private Integer limit;
        private Boolean onlyPrint;

        private static final RepairReq DEFAULT = RepairReq.builder()
                .batchSize(20)
                .limit(1)
                .onlyPrint(true)
                .build();

        public Integer getBatchSize() {
            return Optional.ofNullable(batchSize).orElse(DEFAULT.batchSize);
        }

        public Integer getLimit() {
            return Optional.ofNullable(limit).orElse(DEFAULT.limit);
        }

        public Boolean getOnlyPrint() {
            return Optional.ofNullable(onlyPrint).orElse(DEFAULT.onlyPrint);
        }
    }
}
