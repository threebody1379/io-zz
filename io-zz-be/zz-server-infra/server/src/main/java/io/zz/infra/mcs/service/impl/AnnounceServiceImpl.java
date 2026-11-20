package io.zz.infra.mcs.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.mcs.dao.AnnounceMapper;
import io.zz.infra.mcs.dao.AnnounceViewLogMapper;
import io.zz.infra.mcs.entity.Announce;
import io.zz.infra.mcs.entity.AnnounceViewLog;
import io.zz.infra.mcs.event.inner.AnnounceEventCode;
import io.zz.infra.mcs.event.inner.payload.AnnounceUpsertedPayload;
import io.zz.infra.mcs.service.AnnounceService;
import io.zz.infra.mcs.service.BeanConverter;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnnounceServiceImpl extends ServiceImpl<AnnounceMapper, Announce> implements AnnounceService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final AnnounceViewLogMapper announceViewLogMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Announce announce = req.getAnnounce();
        Zssert.checkNonNull(announce, "公告不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        AnnounceDTO exist = Optional.ofNullable(announce.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Announce::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            announce.setFeature(feature);
        }

        Announce.Status target = Optional.ofNullable(announce.getStatus()).orElse(Announce.Status.DRAFT);
        // 状态是否发生变化（发布/撤销都算）：变化时才发状态变更事件、补发布时间
        boolean statusChanged = exist != null && exist.getStatus() != target;

        boolean isChanged;
        if (announce.getId() == null) {
            announce.setStatus(target);
            announce.setScope(Optional.ofNullable(announce.getScope()).orElse(Announce.Scope.ALL));
            announce.setPriority(Optional.ofNullable(announce.getPriority()).orElse(100));
            // 直接以发布态创建时补上发布时间
            if (target == Announce.Status.PUBLISHED && announce.getPublishTime() == null) {
                announce.setPublishTime(LocalDateTime.now());
            }
            announce.setCreator(req.getOperator().getOperatorName());
            announce.setCreatorId(req.getOperator().getOperatorId());
            announce.setModifier(req.getOperator().getOperatorName());
            announce.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(announce);
        } else {
            // 更新为发布态且此前未发布过：补发布时间
            if (statusChanged && target == Announce.Status.PUBLISHED && Objects.isNull(exist.getPublishTime())) {
                announce.setPublishTime(LocalDateTime.now());
            }
            announce.setModifier(req.getOperator().getOperatorName());
            announce.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(announce, "id");
            isChanged = nonNullContent && updateById(announce);
        }

        AnnounceDTO upserted = list(ListReq.builder().id(announce.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(AnnounceEventCode.ANNOUNCE_UPSERTED,
                    AnnounceUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .announce(upserted)
                .build();
    }

    @Override
    public IPage<AnnounceDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<Announce> page = page(PageConverter.toMybatis(req, Announce.class), req.toQueryWrapper());

        IPage<AnnounceDTO> res = page.convert(beanConverter::fromAnnounce);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<AnnounceDTO> list(ListReq req) {
        QueryWrapper<Announce> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        // 管理端排序：C 端 onlyMine 已在 toQueryWrapper 内固定排序，不再叠加
        if (!BooleanUtils.isTrue(req.getOnlyMine()) && !CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<AnnounceDTO> list = list(wrapper).stream()
                .map(beanConverter::fromAnnounce)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<AnnounceDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        boolean fillViewLogs = BooleanUtils.isTrue(req.getNeedViewLogs());
        boolean fillViewCount = BooleanUtils.isTrue(req.getNeedViewCount());
        boolean fillViewed = BooleanUtils.isTrue(req.getOnlyMine()) && req.getOperator() != null;
        if (fillViewLogs || fillViewCount || fillViewed) {
            Set<Long> announceIds = records.stream().map(Announce::getId).collect(Collectors.toSet());
            // 三个分支只查一次 announce_view_log，再在内存里分别聚合
            List<AnnounceViewLog> logs = announceViewLogMapper.selectList(Wrappers.<AnnounceViewLog>lambdaQuery()
                            .in(AnnounceViewLog::getAnnounceId, announceIds)
                            .last("limit 10000"));
            if (fillViewLogs) {
                Map<Long, List<AnnounceViewLog>> grouped = logs.stream()
                        .collect(Collectors.groupingBy(AnnounceViewLog::getAnnounceId));
                records.forEach(e -> e.setViewLogs(grouped.getOrDefault(e.getId(), List.of())));
            }
            if (fillViewCount) {
                Map<Long, Long> counts = logs.stream()
                        .collect(Collectors.groupingBy(AnnounceViewLog::getAnnounceId, Collectors.counting()));
                records.forEach(e -> e.setViewCount(counts.getOrDefault(e.getId(), 0L)));
            }
            if (fillViewed) {
                Long accountId = req.getOperator().getOperatorId();
                Set<Long> viewedIds = logs.stream()
                        .filter(l -> Objects.equals(l.getAccountId(), accountId))
                        .map(AnnounceViewLog::getAnnounceId)
                        .collect(Collectors.toSet());
                records.forEach(e -> e.setViewed(viewedIds.contains(e.getId())));
            }
        }
    }
}
