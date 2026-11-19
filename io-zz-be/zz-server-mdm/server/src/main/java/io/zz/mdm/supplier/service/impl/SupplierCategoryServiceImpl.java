package io.zz.mdm.supplier.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.supplier.dao.SupplierCategoryMapper;
import io.zz.mdm.supplier.dao.SupplierMapper;
import io.zz.mdm.supplier.domain.Supplier;
import io.zz.mdm.supplier.domain.SupplierCategory;
import io.zz.mdm.supplier.service.BeanConverter;
import io.zz.mdm.supplier.service.SupplierCategoryService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 供应商分类：id_path 分号包裹且含自身；上级创建后不可修改，避免重算整棵子树（ADR-0006 §3）。
 * 禁用前校验无启用子分类、无启用供应商引用；分类只承载层级归属，不提供属性继承。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierCategoryServiceImpl
        extends ServiceImpl<SupplierCategoryMapper, SupplierCategory> implements SupplierCategoryService {

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final SupplierMapper supplierMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        SupplierCategory category = req.getCategory();
        Zssert.checkNonNull(category, "供应商分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");

        SupplierCategoryDTO exist = Optional.ofNullable(category.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "供应商分类不存在");
        }

        // 上级创建后不可修改；parentId 为 null 表示本次不改层级（updateById 忽略 null），显式传不同值才拒绝
        if (exist != null && category.getParentId() != null) {
            Zssert.check(Objects.equals(exist.getParentId(), category.getParentId()),
                    ResultCode.INVALID_PARAMS, "上级分类创建后不可修改");
        }
        SupplierCategory parent = null;
        if (category.getParentId() != null) {
            parent = baseMapper.selectById(category.getParentId());
            Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级分类不存在");
            Zssert.check(parent.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "上级分类[{}]已禁用", parent.getName());
        }

        // 禁用前校验：存在启用子分类或启用供应商引用时拒绝（ADR-0006 §3）
        EnableEnum targetStatus = Optional.ofNullable(category.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        if (targetStatus == EnableEnum.DISABLE && exist != null) {
            Zssert.check(baseMapper.selectCount(Wrappers.<SupplierCategory>lambdaQuery()
                            .eq(SupplierCategory::getParentId, category.getId())
                            .eq(SupplierCategory::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的子分类，不能禁用");
            Zssert.check(supplierMapper.selectCount(Wrappers.<Supplier>lambdaQuery()
                            .eq(Supplier::getCategoryId, category.getId())
                            .eq(Supplier::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的供应商引用，不能禁用");
        }

        if (exist == null) {
            if (StringUtils.isBlank(category.getCode())) {
                category.setCode(seqnoClient.next(SupplierCategory.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<SupplierCategory>lambdaQuery()
                            .eq(SupplierCategory::getCode, category.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "分类编码[{}]已存在", category.getCode());
            if (category.getPriority() == null) {
                category.setPriority(0);
            }
            if (category.getStatus() == null) {
                category.setStatus(EnableEnum.ENABLE);
            }
            category.setCreator(req.getOperator().getOperatorName());
            category.setCreatorId(req.getOperator().getOperatorId());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            // id_path 列宽 512：预留 bigint 最长 20 位 + 两个分号，深度超限落库前显式拒绝
            String parentPath = parent == null ? ""
                    : (StringUtils.isBlank(parent.getIdPath()) ? ";" + parent.getId() + ";" : parent.getIdPath());
            Zssert.check(parentPath.length() + 22 <= 512, ResultCode.INVALID_PARAMS,
                    "分类层级过深（id_path 已达 512 字符上限）");
            try {
                save(category);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("分类编码[{}]已存在", category.getCode());
            }
            // id 由数据库生成，路径在落库后写入一次
            lambdaUpdate().eq(SupplierCategory::getId, category.getId())
                    .set(SupplierCategory::getIdPath, parentPath + category.getId() + ";")
                    .update();
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(category, "id");
            category.setCode(exist.getCode());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(category);
            }
            // 分类无可置空的业务列，updateNullFields 传任何字段都直接报错
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                req.getUpdateNullFields().forEach(field ->
                        Zssert.check(false, ResultCode.INVALID_PARAMS, "字段[{}]不允许置空", field));
            }
        }

        SupplierCategoryDTO upserted = list(ListReq.builder().id(category.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().category(upserted).build();
    }

    @Override
    public IPage<SupplierCategoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SupplierCategory> wrapper = req.toQueryWrapper();
        return page(PageConverter.toMybatis(req, SupplierCategory.class), wrapper)
                .convert(beanConverter::fromCategory);
    }

    @Override
    public List<SupplierCategoryDTO> list(ListReq req) {
        QueryWrapper<SupplierCategory> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromCategory).toList();
    }

    @Override
    public List<SupplierCategoryTreeNodeDTO> tree(TreeReq req) {
        if (req.getLimitSize() == null) {
            req.setLimitSize(10000);
        }
        if (req.getDirection() != null) {
            Long rootId = req.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            SupplierCategory root = baseMapper.selectById(rootId);
            Zssert.checkNonNull(root, ResultCode.INVALID_PARAMS, "分类不存在");
            // 子孙用 id_path 前缀匹配（走 (tenant_id, id_path) 索引），祖先用路径解析
            String pathPrefix = StringUtils.isBlank(root.getIdPath()) ? ";" + rootId + ";" : root.getIdPath();
            Set<Long> ids = req.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<SupplierCategory>lambdaQuery()
                            .likeRight(SupplierCategory::getIdPath, pathPrefix)
                            .last("limit 10000")).stream()
                            .map(SupplierCategory::getId)
                            .collect(Collectors.toCollection(LinkedHashSet::new));
            ids.add(rootId);
            if (req.getIds() != null) {
                ids.retainAll(req.getIds());
            }
            if (ids.isEmpty()) {
                return List.of();
            }
            req.setIds(ids);
        }
        List<SupplierCategoryTreeNodeDTO> nodes = list(req).stream()
                .map(dto -> beanConverter.categoryToTreeNode(dto))
                .toList();
        return TreeUtils.buildTree(nodes, req.getDirection() == null ? req.getRootId() : null);
    }
}
