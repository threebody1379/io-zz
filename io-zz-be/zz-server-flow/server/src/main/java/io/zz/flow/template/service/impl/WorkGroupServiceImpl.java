package io.zz.flow.template.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.template.dao.WorkGroupMapper;
import io.zz.flow.template.dao.WorkGroupMemberMapper;
import io.zz.flow.template.entity.WorkGroup;
import io.zz.flow.template.entity.WorkGroupMember;
import io.zz.flow.template.service.TemplateBeanConverter;
import io.zz.flow.template.service.WorkGroupService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工作组（用户组）维护。
 * <p>
 * 约定：
 * 1. 编码租户内唯一、创建后不可修改；
 * 2. 成员随主表 upsert 全量覆盖（删旧插新），按 personId 去重，一人可加入多个工作组；
 * 3. 审批人解析只取「启用」的工作组成员，禁用组按公共待办降级。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkGroupServiceImpl extends ServiceImpl<WorkGroupMapper, WorkGroup> implements WorkGroupService {

    private final TemplateBeanConverter beanConverter;
    private final WorkGroupMemberMapper workGroupMemberMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        WorkGroup group = req.getGroup();
        Zssert.checkNonNull(group, "工作组不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(group.getName(), "工作组名称不能为空");

        // 旧值：用于特性位叠加与编码保持不变
        WorkGroupDTO exist = Optional.ofNullable(group.getId())
                .map(e -> list(ListReq.builder().id(e).needMembers(true).build()).stream()
                        .findFirst().orElse(null)).orElse(null);
        if (group.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "工作组不存在");
        }

        // 特性位叠加（基于库中旧值）
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(WorkGroup::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            group.setFeature(feature);
        }

        if (exist == null) {
            // 编码：租户内唯一；不传由系统生成
            if (group.getCode() != null) {
                Zssert.check(count(Wrappers.<WorkGroup>lambdaQuery()
                        .eq(WorkGroup::getCode, group.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "工作组编码[{}]已存在", group.getCode());
            } else {
                group.setCode(IdWorker.getIdStr(WorkGroup.class));
            }
            if (group.getPriority() == null) {
                group.setPriority(0);
            }
            if (group.getStatus() == null) {
                group.setStatus(EnableEnum.ENABLE);
            }
            group.setCreator(req.getOperator().getOperatorName());
            group.setCreatorId(req.getOperator().getOperatorId());
            group.setModifier(req.getOperator().getOperatorName());
            group.setModifierId(req.getOperator().getOperatorId());
            save(group);
        } else {
            // 编码创建后不可变
            group.setCode(exist.getCode());
            group.setModifier(req.getOperator().getOperatorName());
            group.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            if (MybatisPlusHelper.nonNullContent(group, "id")) {
                updateById(group);
            }
        }

        // 成员全量覆盖：先删旧成员，再按 personId 去重批量插入（必须在主表落库之后，需要 group.getId()）
        if (req.getMembers() != null) {
            syncMembers(group.getId(), req.getMembers(), req.getOperator());
        }

        WorkGroupDTO upserted = list(ListReq.builder().id(group.getId()).needMembers(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().group(upserted).build();
    }

    /**
     * 成员全量覆盖：删旧插新，同一 personId 只保留一条
     */
    private void syncMembers(Long groupId, List<WorkGroupMember> members, WebOperator operator) {
        workGroupMemberMapper.delete(Wrappers.<WorkGroupMember>lambdaQuery()
                .eq(WorkGroupMember::getGroupId, groupId));

        Map<Long, WorkGroupMember> dedup = members.stream()
                .filter(p -> p.getPersonId() != null)
                .collect(Collectors.toMap(WorkGroupMember::getPersonId, p -> p,
                        (a, b) -> a, LinkedHashMap::new));
        List<WorkGroupMember> inserts = dedup.values().stream()
                .map(e -> e.toBuilder()
                        .id(null)
                        .groupId(groupId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build())
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(inserts)) {
            workGroupMemberMapper.insert(inserts);
        }
    }

    @Override
    public IPage<WorkGroupDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<WorkGroup> wrapper = req.toQueryWrapper();
        IPage<WorkGroup> page = page(PageConverter.toMybatis(req, WorkGroup.class), wrapper);

        IPage<WorkGroupDTO> res = page.convert(beanConverter::fromWorkGroup);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<WorkGroupDTO> list(ListReq req) {
        QueryWrapper<WorkGroup> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<WorkGroupDTO> list = list(wrapper).stream()
                .map(beanConverter::fromWorkGroup)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(WorkGroup.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public List<Long> memberPersonIds(Set<Long> groupIds) {
        if (CollectionUtils.isEmpty(groupIds)) {
            return Collections.emptyList();
        }
        // 只取启用状态的工作组成员；组不存在/全部禁用时返回空，审批人按公共待办降级
        List<WorkGroupDTO> groups = list(ListReq.builder()
                .ids(groupIds)
                .status(EnableEnum.ENABLE)
                .needMembers(true)
                .limitSize(10000)
                .build());
        return groups.stream()
                .map(WorkGroupDTO::getMembers)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .map(WorkGroupMember::getPersonId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /**
     * 关联成员一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<WorkGroupDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedMembers())) {
            return;
        }
        Set<Long> groupIds = records.stream().map(WorkGroup::getId).collect(Collectors.toSet());
        Map<Long, List<WorkGroupMember>> members = workGroupMemberMapper.selectList(
                        Wrappers.<WorkGroupMember>lambdaQuery()
                                .in(WorkGroupMember::getGroupId, groupIds)
                                .last("limit 10000")
                                .orderByAsc(WorkGroupMember::getId)).stream()
                .collect(Collectors.groupingBy(WorkGroupMember::getGroupId));
        records.forEach(e -> e.setMembers(members.get(e.getId())));
    }
}
