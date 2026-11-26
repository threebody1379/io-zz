package io.zz.mdm.foundation.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.foundation.dao.CategoryMapper;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.mdm.foundation.service.BeanConverter;
import io.zz.mdm.customer.dao.CustomerMapper;
import io.zz.mdm.customer.domain.Customer;
import io.zz.mdm.foundation.service.CategoryService;
import io.zz.mdm.material.dao.MaterialMapper;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.org.dao.PostMapper;
import io.zz.mdm.org.domain.Post;
import io.zz.mdm.material.dao.SkuMapper;
import io.zz.mdm.material.entity.Sku;
import io.zz.mdm.store.dao.StoreMapper;
import io.zz.mdm.store.domain.Store;
import io.zz.mdm.supplier.dao.SupplierMapper;
import io.zz.mdm.supplier.domain.Supplier;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 通用分类：id_path 分号包裹且含自身；上级创建后不可修改，所有查询与写入按 type 隔离。
 * 禁用前校验同类型子分类与对应主档引用；分类不承载属性绑定。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl extends ServiceImpl<CategoryMapper, Category> implements CategoryService {

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final MaterialMapper materialMapper;
    private final SupplierMapper supplierMapper;
    private final CustomerMapper customerMapper;
    private final StoreMapper storeMapper;
    private final PostMapper postMapper;
    private final SkuMapper skuMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(CategoryType type, UpsertReq req) {
        Zssert.checkNonNull(type, "分类类型不能为空");
        Category category = req.getCategory();
        Zssert.checkNonNull(category, "分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");
        String label = type.getDesc();

        CategoryDTO exist = Optional.ofNullable(category.getId())
                .map(id -> list(type, ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "%s不存在", label);
        }

        // 上级创建后不可修改；parentId 为 null 表示本次不改层级（updateById 忽略 null）。
        if (exist != null && category.getParentId() != null) {
            Zssert.check(Objects.equals(exist.getParentId(), category.getParentId()),
                    ResultCode.INVALID_PARAMS, "上级分类创建后不可修改");
        }
        Category parent = null;
        if (category.getParentId() != null) {
            parent = baseMapper.selectById(category.getParentId());
            Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级分类不存在");
            Zssert.check(parent.getType() == type,
                    ResultCode.INVALID_PARAMS, "上级分类类型不匹配");
            Zssert.check(parent.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "上级分类[{}]已禁用", parent.getName());
        }

        EnableEnum targetStatus = Optional.ofNullable(category.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        if (targetStatus == EnableEnum.DISABLE && exist != null) {
            Zssert.check(baseMapper.selectCount(Wrappers.<Category>lambdaQuery()
                            .eq(Category::getType, type)
                            .eq(Category::getParentId, category.getId())
                            .eq(Category::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的子分类，不能禁用");
            long refCount = switch (type) {
                case MATERIAL -> materialMapper.selectCount(Wrappers.<Material>lambdaQuery()
                        .eq(Material::getCategoryId, category.getId())
                        .eq(Material::getStatus, EnableEnum.ENABLE));
                case SKU -> skuMapper.selectCount(Wrappers.<Sku>lambdaQuery()
                        .eq(Sku::getCategoryId, category.getId())
                        .eq(Sku::getStatus, EnableEnum.ENABLE));
                case SUPPLIER -> supplierMapper.selectCount(Wrappers.<Supplier>lambdaQuery()
                        .eq(Supplier::getCategoryId, category.getId())
                        .eq(Supplier::getStatus, EnableEnum.ENABLE));
                case CUSTOMER -> customerMapper.selectCount(Wrappers.<Customer>lambdaQuery()
                        .eq(Customer::getCategoryId, category.getId())
                        .eq(Customer::getStatus, EnableEnum.ENABLE));
                case STORE -> storeMapper.selectCount(Wrappers.<Store>lambdaQuery()
                        .eq(Store::getCategoryId, category.getId())
                        .eq(Store::getStatus, EnableEnum.ENABLE));
                case POST -> postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                        .eq(Post::getCategoryId, category.getId())
                        .eq(Post::getStatus, EnableEnum.ENABLE));
            };
            Zssert.check(refCount == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的%s引用，不能禁用", label);
        }

        if (exist == null) {
            category.setType(type);
            if (StringUtils.isBlank(category.getCode())) {
                category.setCode(seqnoClient.next(type.getSeqnoScene()));
            }
            Zssert.check(count(Wrappers.<Category>lambdaQuery()
                            .eq(Category::getType, type)
                            .eq(Category::getCode, category.getCode())) == 0,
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
            // id_path 列宽 512：预留 bigint 最长 20 位十进制 + 两个分号，深度超限在落库前显式拒绝
            String parentPath = parent == null ? ""
                    : (StringUtils.isBlank(parent.getIdPath()) ? ";" + parent.getId() + ";" : parent.getIdPath());
            Zssert.check(parentPath.length() + 22 <= 512, ResultCode.INVALID_PARAMS,
                    "分类层级过深（id_path 已达 512 字符上限）");
            try {
                save(category);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("分类编码[{}]已存在", category.getCode());
            }
            lambdaUpdate().eq(Category::getId, category.getId())
                    .set(Category::getIdPath, parentPath + category.getId() + ";")
                    .update();
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被当成「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(category, "id");
            category.setCode(exist.getCode());
            category.setType(exist.getType());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(category);
            }
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                req.getUpdateNullFields().forEach(field ->
                        Zssert.check(false, ResultCode.INVALID_PARAMS, "字段[{}]不允许置空", field));
            }
        }

        CategoryDTO upserted = list(type, ListReq.builder().id(category.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().category(upserted).build();
    }

    @Override
    public IPage<CategoryDTO> page(CategoryType type, PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Category> wrapper = req.toQueryWrapper(type);
        return page(PageConverter.toMybatis(req, Category.class), wrapper)
                .convert(beanConverter::fromCategory);
    }

    @Override
    public List<CategoryDTO> list(CategoryType type, ListReq req) {
        QueryWrapper<Category> wrapper = req.toQueryWrapper(type)
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromCategory).toList();
    }

    @Override
    public List<CategoryTreeNodeDTO> tree(CategoryType type, TreeReq req) {
        if (req.getLimitSize() == null) {
            req.setLimitSize(10000);
        }
        if (req.getDirection() != null) {
            Long rootId = req.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            Category root = baseMapper.selectById(rootId);
            Zssert.checkNonNull(root, ResultCode.INVALID_PARAMS, "分类不存在");
            Zssert.check(root.getType() == type,
                    ResultCode.INVALID_PARAMS, "分类类型不匹配");
            String pathPrefix = StringUtils.isBlank(root.getIdPath()) ? ";" + rootId + ";" : root.getIdPath();
            Set<Long> ids = req.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<Category>lambdaQuery()
                            .eq(Category::getType, type)
                            .likeRight(Category::getIdPath, pathPrefix)
                            .last("limit 10000")).stream()
                            .map(Category::getId)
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
        List<CategoryTreeNodeDTO> nodes = list(type, req).stream()
                .map(beanConverter::categoryToTreeNode)
                .toList();
        return TreeUtils.buildTree(nodes, req.getDirection() == null ? req.getRootId() : null);
    }
}
