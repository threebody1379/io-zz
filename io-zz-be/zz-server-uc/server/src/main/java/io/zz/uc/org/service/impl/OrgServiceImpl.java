package io.zz.uc.org.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.uc.org.dao.OrgMapper;
import io.zz.uc.org.entity.Org;
import io.zz.uc.org.event.inner.OrgEventCode;
import io.zz.uc.org.event.inner.payload.OrgUpsertedPayload;
import io.zz.uc.org.service.OrgBeanConverter;
import io.zz.uc.org.service.OrgService;
import io.zz.uc.user.dao.UserMapper;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.service.UserBeanConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrgServiceImpl extends ServiceImpl<OrgMapper, Org> implements OrgService {

    private final EventProducer eventProducer;
    private final OrgBeanConverter orgBeanConverter;
    private final UserBeanConverter userBeanConverter;
    private final UserMapper userMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Org org = req.getOrg();
        Zssert.checkNonNull(org, "部门不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        OrgDTO exist = Optional.ofNullable(org.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        // 维护层级路径
        if (org.getParentId() != null) {
            Org parent = getById(org.getParentId());
            Zssert.check(parent != null, ResultCode.INVALID_PARAMS, "上级部门不存在");
            org.setIdPath(Optional.ofNullable(parent.getIdPath())
                    .map(path -> path + ";" + org.getParentId())
                    .orElse(String.valueOf(org.getParentId())));
        }

        boolean isChanged;
        if (org.getId() == null) {
            Zssert.checkStringNotEmpty(org.getName(), "部门名称不能为空");
            if (org.getCode() != null) {
                Zssert.check(count(Wrappers.<Org>lambdaQuery().eq(Org::getCode, org.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "部门编码[{}]已存在", org.getCode());
            }
            org.setCreator(req.getOperator().getOperatorName());
            org.setCreatorId(req.getOperator().getOperatorId());
            org.setModifier(req.getOperator().getOperatorName());
            org.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(org);
        } else {
            if (org.getParentId() != null && exist != null) {
                Zssert.check(org.getParentId().equals(exist.getParentId()), ResultCode.INVALID_PARAMS, "上级部门不能修改");
            }
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(org, "id");
            org.setModifier(req.getOperator().getOperatorName());
            org.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(org);
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Org> nullUpdater = Wrappers.<Org>update().eq("id", org.getId());
                req.getUpdateNullFields().forEach(field -> nullUpdater.set(EntityColumnUtils.columnOf(Org.class, field), null));
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        OrgDTO upserted = list(ListReq.builder().id(org.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OrgEventCode.ORG_UPSERTED,
                    OrgUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .build());
        }
        return UpsertDTO.builder()
                .org(upserted)
                .build();
    }

    @Override
    public IPage<OrgDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Org> wrapper = req.toQueryWrapper();
        IPage<Org> page = page(PageConverter.toMybatis(req, Org.class), wrapper);
        IPage<OrgDTO> converted = page.convert(orgBeanConverter::fromOrg);
        // 修复：原实现 assemble 后又重新 convert，导致上级部门/部门主管姓名等回填被丢弃
        assemble(converted.getRecords(), req);
        return converted;
    }

    @Override
    public List<OrgDTO> list(ListReq req) {
        QueryWrapper<Org> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<OrgDTO> records = list(wrapper).stream()
                .map(orgBeanConverter::fromOrg)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    @Override
    public List<OrgTreeNodeDTO> tree(TreeReq treeReq) {
        // direction 不为空：按 rootId 的 idPath 解析祖先链 / 子孙范围，再构建树
        if (treeReq.getDirection() != null) {
            Long rootId = treeReq.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            Org root = getById(rootId);
            Zssert.check(root != null, ResultCode.INVALID_PARAMS, "部门不存在");
            // 祖先：idPath 即祖先链（含自身）；子孙：idPath 命中 ";rootId;" 片段
            Set<Long> ids = treeReq.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<Org>lambdaQuery()
                    .like(Org::getIdPath, ";" + rootId + ";")
                    .last("limit 10000")).stream()
                    .map(Org::getId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            ids.add(rootId);
            // 与调用方传入的 ids 取交集，保持既有过滤语义
            if (treeReq.getIds() != null) {
                ids.retainAll(treeReq.getIds());
            }
            if (ids.isEmpty()) {
                return List.of();
            }
            treeReq.setIds(ids);
        }
        List<OrgTreeNodeDTO> orgs = list(treeReq).stream()
                .map(e -> {
                    OrgTreeNodeDTO node = orgBeanConverter.orgToTree(e);
                    // leader 回填发生在 list 阶段的 assemble（needLeader=true），此处带到树节点
                    node.setLeader(e.getLeader());
                    return node;
                })
                .toList();

        // direction 模式为局部祖先链 / 子树，根节点按「parentId 不在集合中」自动识别
        return TreeUtils.buildTree(orgs, treeReq.getDirection() == null ? treeReq.getRootId() : null);
    }

    private void assemble(List<OrgDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (BooleanUtils.isTrue(req.getNeedParent())) {
            Set<Long> parentIds = records.stream().map(OrgDTO::getParentId).filter(Objects::nonNull).collect(Collectors.toSet());
            Map<Long, OrgDTO> parentMap = list(ListReq.builder().ids(parentIds).build()).stream()
                    .collect(Collectors.toMap(OrgDTO::getId, e -> e));
            records.forEach(e -> e.setParent(parentMap.get(e.getParentId())));
        }
        // 部门主管：表中只存 leader_id，按需批量回填主管用户信息
        if (BooleanUtils.isTrue(req.getNeedLeader())) {
            Set<Long> leaderIds = records.stream()
                    .map(Org::getLeaderId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!leaderIds.isEmpty()) {
                Map<Long, User> leaderMap = userMapper.selectList(Wrappers.<User>lambdaQuery()
                                .in(User::getId, leaderIds)
                                .last("limit 10000")).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));
                // 直接复用 user 域转换器：org 接口属对外输出，needPlain=false（加密字段打码）
                records.forEach(e -> e.setLeader(
                        userBeanConverter.fromUser(leaderMap.get(e.getLeaderId()), false)));
            }
        }
    }

}
