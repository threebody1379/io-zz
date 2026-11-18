package io.zz.mdm.material.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.material.MdmSceneCode;
import io.zz.mdm.material.dao.MaterialAttrMapper;
import io.zz.mdm.material.dao.MaterialCategoryAttrMapper;
import io.zz.mdm.material.dao.MaterialCategoryMapper;
import io.zz.mdm.material.dao.MaterialMapper;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.MaterialAttr;
import io.zz.mdm.material.entity.MaterialCategory;
import io.zz.mdm.material.entity.MaterialCategoryAttr;
import io.zz.mdm.material.service.BeanConverter;
import io.zz.mdm.material.service.MaterialCategoryService;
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
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 物料分类：id_path 分号包裹且含自身；上级创建后不可修改，避免重算整棵子树（ADR §3）。
 * 分类-属性绑定作为子表随分类 upsert 全量维护。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialCategoryServiceImpl
        extends ServiceImpl<MaterialCategoryMapper, MaterialCategory> implements MaterialCategoryService {

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final MaterialMapper materialMapper;
    private final MaterialAttrMapper attrMapper;
    private final MaterialCategoryAttrMapper categoryAttrMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MaterialCategory category = req.getCategory();
        Zssert.checkNonNull(category, "物料分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");

        MaterialCategoryDTO exist = Optional.ofNullable(category.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "物料分类不存在");
        }

        // 上级创建后不可修改；确需调整走「新增 + 数据搬迁」。
        // parentId 为 null 表示本次不改层级（updateById 忽略 null），只有显式传了不同值才拒绝。
        if (exist != null && category.getParentId() != null) {
            Zssert.check(Objects.equals(exist.getParentId(), category.getParentId()),
                    ResultCode.INVALID_PARAMS, "上级分类创建后不可修改");
        }
        MaterialCategory parent = null;
        if (category.getParentId() != null) {
            parent = baseMapper.selectById(category.getParentId());
            Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级分类不存在");
            Zssert.check(parent.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "上级分类[{}]已禁用", parent.getName());
        }

        // 禁用前校验：存在启用子分类或启用物料引用时拒绝（ADR §3）
        EnableEnum targetStatus = Optional.ofNullable(category.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        if (targetStatus == EnableEnum.DISABLE && exist != null) {
            Zssert.check(baseMapper.selectCount(Wrappers.<MaterialCategory>lambdaQuery()
                            .eq(MaterialCategory::getParentId, category.getId())
                            .eq(MaterialCategory::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的子分类，不能禁用");
            Zssert.check(materialMapper.selectCount(Wrappers.<Material>lambdaQuery()
                            .eq(Material::getCategoryId, category.getId())
                            .eq(Material::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的物料引用，不能禁用");
        }

        if (exist == null) {
            if (StringUtils.isBlank(category.getCode())) {
                category.setCode(seqnoClient.next(MdmSceneCode.MATERIAL_CATEGORY));
            }
            Zssert.check(count(Wrappers.<MaterialCategory>lambdaQuery().eq(MaterialCategory::getCode, category.getCode())) == 0,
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
                // 并发下「先查后插」拦不住重码，唯一键异常统一翻译成参数错误
                throw ResultCode.INVALID_PARAMS.toException("分类编码[{}]已存在", category.getCode());
            }
            // id 由数据库生成，路径在落库后写入一次
            lambdaUpdate().eq(MaterialCategory::getId, category.getId())
                    .set(MaterialCategory::getIdPath, parentPath + category.getId() + ";")
                    .update();
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被当成「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(category, "id");
            category.setCode(exist.getCode());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(category);
            }
            // 分类无可置空的业务列（parentId 不可改），updateNullFields 传任何字段都直接报错，避免 SQL 异常
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                req.getUpdateNullFields().forEach(field ->
                        Zssert.check(false, ResultCode.INVALID_PARAMS, "字段[{}]不允许置空", field));
            }
        }

        // 子表整体维护：传 null 不改动；传空列表清空绑定
        if (req.getAttrs() != null) {
            saveAttrs(category.getId(), req.getAttrs(), req.getOperator());
        }

        MaterialCategoryDTO upserted = list(ListReq.builder().id(category.getId()).needAttrs(true).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().category(upserted).build();
    }

    /**
     * 全量覆盖分类下的属性绑定：不在列表中的旧绑定物理删除，其余按 id 分新增/更新两批提交。
     */
    private void saveAttrs(Long categoryId, List<MaterialCategoryAttr> attrs, WebOperator operator) {
        List<MaterialCategoryAttr> existing = categoryAttrMapper.selectList(
                Wrappers.<MaterialCategoryAttr>lambdaQuery()
                        .eq(MaterialCategoryAttr::getCategoryId, categoryId)
                        .last("limit 10000"));
        Map<Long, MaterialCategoryAttr> existingById = existing.stream()
                .collect(Collectors.toMap(MaterialCategoryAttr::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = attrs.stream().map(MaterialCategoryAttr::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(MaterialCategoryAttr::getId)
                .filter(id -> !keepIds.contains(id)).toList();
        if (!toDelete.isEmpty()) {
            categoryAttrMapper.deleteBatchIds(toDelete);
        }

        Set<Long> seenAttrIds = new HashSet<>();
        List<MaterialCategoryAttr> inserts = new ArrayList<>();
        List<MaterialCategoryAttr> updates = new ArrayList<>();
        for (MaterialCategoryAttr attr : attrs) {
            Zssert.checkNonNull(attr.getAttrId(), ResultCode.INVALID_PARAMS, "属性ID不能为空");
            Zssert.check(seenAttrIds.add(attr.getAttrId()), ResultCode.INVALID_PARAMS, "属性[{}]重复绑定", attr.getAttrId());
            Zssert.checkNonNull(attrMapper.selectById(attr.getAttrId()),
                    ResultCode.INVALID_PARAMS, "属性定义不存在");
            Zssert.check(categoryAttrMapper.selectCount(Wrappers.<MaterialCategoryAttr>lambdaQuery()
                            .eq(MaterialCategoryAttr::getCategoryId, categoryId)
                            .eq(MaterialCategoryAttr::getAttrId, attr.getAttrId())
                            .ne(attr.getId() != null, MaterialCategoryAttr::getId, attr.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "该分类已绑定属性[{}]", attr.getAttrId());

            if (attr.getId() == null) {
                inserts.add(attr.toBuilder()
                        .categoryId(categoryId)
                        // null = 继承属性定义上的必填设置，只有显式 false 才覆盖为「非必填」
                        .isRequired(attr.getIsRequired())
                        .priority(Optional.ofNullable(attr.getPriority()).orElse(0))
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(attr.getId()),
                        ResultCode.INVALID_PARAMS, "绑定关系不属于当前分类");
                updates.add(attr.toBuilder()
                        .categoryId(categoryId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (!inserts.isEmpty()) {
            categoryAttrMapper.insert(inserts);
        }
        if (!updates.isEmpty()) {
            categoryAttrMapper.updateById(updates);
        }
    }

    @Override
    public IPage<MaterialCategoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MaterialCategory> wrapper = req.toQueryWrapper();
        IPage<MaterialCategoryDTO> res = page(PageConverter.toMybatis(req, MaterialCategory.class), wrapper)
                .convert(beanConverter::fromCategory);
        if (!res.getRecords().isEmpty()) {
            assemble(res.getRecords(), req);
        }
        return res;
    }

    @Override
    public List<MaterialCategoryDTO> list(ListReq req) {
        QueryWrapper<MaterialCategory> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<MaterialCategoryDTO> list = list(wrapper).stream().map(beanConverter::fromCategory).toList();
        assemble(list, req);
        return list;
    }

    @Override
    public List<MaterialCategoryTreeNodeDTO> tree(TreeReq req) {
        if (req.getLimitSize() == null) {
            req.setLimitSize(10000);
        }
        if (req.getDirection() != null) {
            Long rootId = req.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            MaterialCategory root = baseMapper.selectById(rootId);
            Zssert.check(root != null, ResultCode.INVALID_PARAMS, "分类不存在");
            // 子孙用 id_path 前缀匹配（走 (tenant_id, id_path) 索引），祖先用路径解析，避免前导通配全表扫
            String pathPrefix = StringUtils.isBlank(root.getIdPath()) ? ";" + rootId + ";" : root.getIdPath();
            Set<Long> ids = req.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<MaterialCategory>lambdaQuery()
                            .likeRight(MaterialCategory::getIdPath, pathPrefix)
                            .last("limit 10000")).stream()
                            .map(MaterialCategory::getId)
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
        List<MaterialCategoryTreeNodeDTO> nodes = list(req).stream()
                .map(dto -> {
                    MaterialCategoryTreeNodeDTO node = beanConverter.categoryToTreeNode(dto);
                    node.setAttrs(dto.getAttrs());
                    return node;
                }).toList();
        return TreeUtils.buildTree(nodes, req.getDirection() == null ? req.getRootId() : null);
    }

    /** 批量装配分类下绑定的属性，禁止循环内查库 */
    private void assemble(List<MaterialCategoryDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedAttrs())) {
            return;
        }
        Set<Long> categoryIds = records.stream().map(MaterialCategory::getId).collect(Collectors.toSet());
        Map<Long, List<MaterialCategoryAttr>> attrs = categoryAttrMapper.selectList(
                        Wrappers.<MaterialCategoryAttr>lambdaQuery()
                                .in(MaterialCategoryAttr::getCategoryId, categoryIds)
                                .last("limit 10000")
                                .orderByAsc(MaterialCategoryAttr::getPriority)).stream()
                .collect(Collectors.groupingBy(MaterialCategoryAttr::getCategoryId));
        records.forEach(e -> e.setAttrs(attrs.get(e.getId())));
    }
}
