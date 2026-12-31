package io.zz.flow.instance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.instance.dao.InstanceCcMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceCc;
import io.zz.flow.instance.event.inner.FlowEventCode;
import io.zz.flow.instance.event.inner.payload.InstanceCcUpsertedPayload;
import io.zz.flow.instance.service.InstanceBeanConverter;
import io.zz.flow.instance.service.InstanceCcService;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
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
 * 流程抄送记录查询：抄送我的列表 / 详情 / 统计。
 * <p>
 * 查询约束：
 * 1. 单表条件走 {@link ListReq#toQueryWrapper()}；
 * 2. 申请标题 / 申请状态属于申请单而非抄送记录，先按实例条件查出实例ID集合，再对抄送记录 IN 过滤；
 * 3. 实例摘要按需批量装配（needInstance=true），空结果不继续查子表。
 */
@Slf4j
@Service
public class InstanceCcServiceImpl extends ServiceImpl<InstanceCcMapper, InstanceCc> implements InstanceCcService {

    /** 按实例条件预过滤时的最大实例数（防止 IN 过大） */
    private static final int INSTANCE_FILTER_LIMIT = 10_000;

    private final InstanceBeanConverter beanConverter;
    private final InstanceService instanceService;
    private final EventProducer eventProducer;

    /**
     * 显式构造器：{@code instanceService} 标 {@link Lazy} 以打破
     * {@code InstanceCcServiceImpl → InstanceServiceImpl → InstanceCcSynchronizer → InstanceCcServiceImpl}
     * 的循环依赖；instanceService 仅用于查询装配（resolveInstanceIds / assemble），首次调用时才解析，无副作用。
     */
    public InstanceCcServiceImpl(InstanceBeanConverter beanConverter,
                                 @Lazy InstanceService instanceService,
                                 EventProducer eventProducer) {
        this.beanConverter = beanConverter;
        this.instanceService = instanceService;
        this.eventProducer = eventProducer;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "更新请求不能为空");
        InstanceCc cc = req.getCc();
        Zssert.checkNonNull(cc, "抄送记录不能为空");
        WebOperator op = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

        // 抄送只新增不修改：先按业务幂等键查，避免每条同步都吃一次唯一键冲突
        InstanceCc exist = baseMapper.selectList(Wrappers.<InstanceCc>lambdaQuery()
                        .eq(InstanceCc::getInstanceId, cc.getInstanceId())
                        .eq(InstanceCc::getNodeId, cc.getNodeId())
                        .eq(InstanceCc::getCcPersonId, cc.getCcPersonId())
                        .last("limit 1"))
                .stream()
                .findFirst()
                .orElse(null);
        if (exist != null) {
            return UpsertDTO.builder().cc(beanConverter.fromInstanceCc(exist)).changed(false).build();
        }

        cc.setCreator(StringUtils.defaultString(op.getOperatorName()));
        cc.setCreatorId(op.getOperatorId());
        cc.setModifier(StringUtils.defaultString(op.getOperatorName()));
        cc.setModifierId(op.getOperatorId());
        try {
            save(cc);
        } catch (DuplicateKeyException e) {
            // 并行分支同时推进 / 多节点同时同步：唯一键已存在，按已存在处理且不发事件
            log.debug("抄送记录已存在：instanceId={}, node={}, ccPersonId={}",
                    cc.getInstanceId(), cc.getNodeId(), cc.getCcPersonId());
            return UpsertDTO.builder().changed(false).build();
        }
        InstanceCcDTO upserted = beanConverter.fromInstanceCc(cc);
        // 只在实际写入时发事件；事件默认走 TransactionUtils.afterCommit，事务回滚不会误发
        eventProducer.send(FlowEventCode.INSTANCE_CC_UPSERTED,
                InstanceCcUpsertedPayload.builder().newValue(upserted).build());
        return UpsertDTO.builder().cc(upserted).changed(true).build();
    }

    @Override
    public IPage<InstanceCcDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<InstanceCc> pageParam = PageConverter.toMybatis(req, InstanceCc.class);
        Set<Long> instanceIds = resolveInstanceIds(req);
        if (instanceIds != null && instanceIds.isEmpty()) {
            // 实例条件无命中：直接返回空页，避免无意义的全表分页
            return pageParam.convert(beanConverter::fromInstanceCc);
        }
        QueryWrapper<InstanceCc> wrapper = req.toQueryWrapper();
        if (instanceIds != null) {
            wrapper.in("instance_id", instanceIds);
        }
        IPage<InstanceCc> page = page(pageParam, wrapper);
        IPage<InstanceCcDTO> res = page.convert(beanConverter::fromInstanceCc);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<InstanceCcDTO> list(ListReq req) {
        Set<Long> instanceIds = resolveInstanceIds(req);
        if (instanceIds != null && instanceIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper<InstanceCc> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (instanceIds != null) {
            wrapper.in("instance_id", instanceIds);
        }
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<InstanceCcDTO> list = list(wrapper).stream()
                .map(beanConverter::fromInstanceCc)
                .collect(Collectors.toList());
        assemble(list, req);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(InstanceCc.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 申请单侧筛选条件 → 实例ID集合。
     *
     * @return null 表示未传实例侧条件（不限制）；空集合表示无命中
     */
    private Set<Long> resolveInstanceIds(ListReq req) {
        if (StringUtils.isBlank(req.getTitleLike()) && req.getStatus() == null) {
            return null;
        }
        return instanceService.list(InstanceService.ListReq.builder()
                        .titleLike(req.getTitleLike())
                        .status(req.getStatus())
                        .limitSize(INSTANCE_FILTER_LIMIT)
                        .build())
                .stream()
                .map(Instance::getId)
                .collect(Collectors.toSet());
    }

    /**
     * 关联数据一次性批量查（limit 10000），按实例ID挂到 DTO。
     */
    private void assemble(List<InstanceCcDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedInstance())) {
            return;
        }
        Set<Long> instanceIds = records.stream()
                .map(InstanceCc::getInstanceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (instanceIds.isEmpty()) {
            return;
        }
        Map<Long, InstanceService.InstanceDTO> instanceMap = instanceService.list(
                        InstanceService.ListReq.builder().ids(instanceIds).limitSize(INSTANCE_FILTER_LIMIT).build())
                .stream()
                .collect(Collectors.toMap(InstanceService.InstanceDTO::getId, e -> e, (a, b) -> a));
        records.forEach(e -> e.setInstance(instanceMap.get(e.getInstanceId())));
    }
}
