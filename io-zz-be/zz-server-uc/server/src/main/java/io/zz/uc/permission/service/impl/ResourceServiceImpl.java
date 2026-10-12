package io.zz.uc.permission.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.base.Strings;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import io.zz.uc.org.service.OrgService;
import io.zz.uc.permission.dao.ResourceMapper;
import io.zz.uc.permission.dao.RoleResourceMapper;
import io.zz.uc.permission.dao.UserRoleMapper;
import io.zz.uc.permission.entity.Resource;
import io.zz.uc.permission.entity.RoleResource;
import io.zz.uc.permission.entity.UserRole;
import io.zz.uc.permission.event.inner.PermissionEventCode;
import io.zz.uc.permission.event.inner.payload.ResourceUpsertedPayload;
import io.zz.uc.permission.service.PermissionBeanConverter;
import io.zz.uc.permission.service.ResourceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceServiceImpl extends ServiceImpl<ResourceMapper, Resource> implements ResourceService {

    private final EventProducer eventProducer;
    private final PermissionBeanConverter permissionBeanConverter;
    private final UserRoleMapper userRoleMapper;
    private final RoleResourceMapper roleResourceMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Resource resource = req.getResource();
        Zssert.checkNonNull(resource, "资源不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");


        ResourceDTO exist = Optional.ofNullable(resource.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        // 特性位：开启/关闭（未传则保持不变）
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Resource::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature,
                    Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature,
                    Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            resource.setFeature(feature);
        }

        // 维护层级路径
        if (resource.getParentId() != null) {
            Resource parent = getById(resource.getParentId());
            Zssert.check(parent != null, ResultCode.INVALID_PARAMS, "父资源不存在");
            resource.setIdPath(Optional.ofNullable(parent.getIdPath())
                    .map(path -> path + ";" + resource.getParentId())
                    .orElse(String.valueOf(resource.getParentId())));
        } else {
            resource.setIdPath(null);
        }

        boolean isChanged;
        if (resource.getId() == null) {
            resource.setCreator(req.getOperator().getOperatorName());
            resource.setCreatorId(req.getOperator().getOperatorId());
            resource.setModifier(req.getOperator().getOperatorName());
            resource.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(resource);
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(resource, "id");
            resource.setModifier(req.getOperator().getOperatorName());
            resource.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(resource);
        }

        ResourceDTO upserted = list(ListReq.builder().id(resource.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(PermissionEventCode.RESOURCE_UPSERTED,
                    ResourceUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .build());
        }
        return UpsertDTO.builder()
                .resource(upserted)
                .build();
    }

    @Override
    public IPage<ResourceDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("idPath__ASC", "priority__ASC"));
        }
        QueryWrapper<Resource> wrapper = req.toQueryWrapper();
        IPage<Resource> page = page(PageConverter.toMybatis(req, Resource.class), wrapper);
        return page.convert(permissionBeanConverter::fromResource);
    }

    @Override
    public List<ResourceDTO> list(ListReq req) {
        QueryWrapper<Resource> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (CollectionUtils.isEmpty(req.getOrderByAsc())) {
            wrapper.lambda().orderByAsc(Resource::getIdPath).orderByAsc(Resource::getPriority);
        } else {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(permissionBeanConverter::fromResource)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Resource.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public List<ResourceTreeNodeDTO> tree(TreeReq treeReq) {
        List<ResourceTreeNodeDTO> resources = list(treeReq).stream()
                .map(permissionBeanConverter::resourceToTree)
                .toList();

        return TreeUtils.buildTree(resources, treeReq.getRootId());
    }
}
