package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketGroupItemMapper;
import io.zz.ticket.ticket.dao.TicketGroupMapper;
import io.zz.ticket.ticket.entity.TicketGroup;
import io.zz.ticket.ticket.entity.TicketGroupItem;
import io.zz.ticket.ticket.event.inner.TicketGroupEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketGroupUpsertedPayload;
import io.zz.ticket.ticket.service.GroupBeanConverter;
import io.zz.ticket.ticket.service.TicketGroupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketGroupServiceImpl extends ServiceImpl<TicketGroupMapper, TicketGroup> implements TicketGroupService {

    private final EventProducer eventProducer;
    private final GroupBeanConverter beanConverter;
    private final TicketGroupItemMapper ticketGroupItemMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        TicketGroup group = req.getGroup();
        Zssert.checkNonNull(group, "班组不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        GroupDTO exist = Optional.ofNullable(group.getId())
                .map(e -> list(ListReq.builder().id(e).needMembers(true).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(TicketGroup::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            group.setFeature(feature);
        }

        boolean isChanged;
        if (group.getId() == null) {
            group.setCreator(req.getOperator().getOperatorName());
            group.setCreatorId(req.getOperator().getOperatorId());
            group.setModifier(req.getOperator().getOperatorName());
            group.setModifierId(req.getOperator().getOperatorId());
            if (group.getStatus() == null) {
                group.setStatus(EnableEnum.ENABLE);
            }
            isChanged = true;
            save(group);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(group, "id");
            group.setModifier(req.getOperator().getOperatorName());
            group.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(group);
        }

        // 成员全量覆盖：先删旧成员，再按 userId 去重批量插入（必须在主表落库之后，需要 group.getId()）
        if (req.getItems() != null) {
            ticketGroupItemMapper.delete(Wrappers.<TicketGroupItem>lambdaQuery()
                    .eq(TicketGroupItem::getGroupId, group.getId()));

            Map<Long, TicketGroupItem> dedup = req.getItems().stream()
                    .filter(p -> p.getUserId() != null)
                    .collect(Collectors.toMap(TicketGroupItem::getUserId, p -> p,
                            (a, b) -> a, LinkedHashMap::new));
            List<TicketGroupItem> inserts = dedup.values().stream()
                    .map(e -> e.toBuilder()
                            .id(null)
                            .groupId(group.getId())
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build())
                    .collect(Collectors.toList());
            if (!CollectionUtils.isEmpty(inserts)) {
                ticketGroupItemMapper.insert(inserts);
            }
            isChanged = true;
        }

        GroupDTO upserted = list(ListReq.builder().id(group.getId()).needMembers(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(TicketGroupEventCode.TICKET_GROUP_UPSERTED,
                    TicketGroupUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .group(upserted)
                .build();
    }

    @Override
    public IPage<GroupDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<TicketGroup> wrapper = req.toQueryWrapper();
        IPage<TicketGroup> page = page(PageConverter.toMybatis(req, TicketGroup.class), wrapper);

        IPage<GroupDTO> res = page.convert(beanConverter::fromGroup);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<GroupDTO> list(ListReq req) {
        QueryWrapper<TicketGroup> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<GroupDTO> list = list(wrapper).stream()
                .map(beanConverter::fromGroup)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(TicketGroup.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联成员一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<GroupDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> groupIds = records.stream().map(TicketGroup::getId).collect(Collectors.toSet());
        Map<Long, List<TicketGroupItem>> members = ticketGroupItemMapper.selectList(
                        Wrappers.<TicketGroupItem>lambdaQuery()
                                .in(TicketGroupItem::getGroupId, groupIds)
                                .last("limit 10000")
                                .orderByAsc(TicketGroupItem::getId)).stream()
                .collect(Collectors.groupingBy(TicketGroupItem::getGroupId));
        records.forEach(e -> e.setMembers(members.get(e.getId())));
    }
}
