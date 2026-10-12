package io.zz.uc.org.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.uc.org.dao.OrgMapper;
import io.zz.uc.org.entity.Org;
import io.zz.uc.org.event.inner.OrgEventCode;
import io.zz.uc.org.event.inner.payload.OrgUpsertedPayload;
import io.zz.uc.org.service.OrgBeanConverter;
import io.zz.uc.org.service.OrgService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrgServiceImpl extends ServiceImpl<OrgMapper, Org> implements OrgService {

    private final EventProducer eventProducer;
    private final OrgBeanConverter orgBeanConverter;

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
        assemble(converted.getRecords(), req);
        return page.convert(orgBeanConverter::fromOrg);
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
        List<OrgTreeNodeDTO> orgs = list(treeReq).stream()
                .map(orgBeanConverter::orgToTree)
                .toList();

        return TreeUtils.buildTree(orgs, treeReq.getRootId());
    }

    private void assemble(List<OrgDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> orgIds = records.stream().map(OrgDTO::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedParent())) {
            Set<Long> parentIds = records.stream().map(OrgDTO::getParentId).filter(Objects::nonNull).collect(Collectors.toSet());
            Map<Long, OrgDTO> parentMap = list(ListReq.builder().ids(parentIds).build()).stream()
                    .collect(Collectors.toMap(OrgDTO::getId, e -> e));
            records.forEach(e -> e.setParent(parentMap.get(e.getParentId())));
        }
    }
}
