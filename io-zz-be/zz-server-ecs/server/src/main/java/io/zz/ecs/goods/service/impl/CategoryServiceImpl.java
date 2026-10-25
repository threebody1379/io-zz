package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.CategoryMapper;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.ecs.goods.entity.Category;
import io.zz.ecs.goods.service.AttachmentService;
import io.zz.ecs.goods.service.AttrRefService;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.ecs.goods.service.CategoryService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.util.CollectionUtils;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 商品分类（树形）维护。
 * <p>
 * 树形约束：
 * 1. parentId 指向上级分类，根节点为 null（前端上级下拉不选即为顶级分类）；
 * 2. idPath 记录祖先 id 链，分号包裹且含自身（如 {@code ;1;5;}），便于按层级/子树检索；
 * 3. 上级分类创建后不可修改（同 OrgServiceImpl），idPath 只在创建时计算一次，无需级联刷新子树。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl
        extends ServiceImpl<CategoryMapper, Category> implements CategoryService {

    private static final RefTypeEnum REF_TYPE_CATEGORY = RefTypeEnum.CATEGORY;

    private final BeanConverter beanConverter;
    private final AttachmentService attachmentService;
    private final AttrRefService attrRefService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Category category = req.getCategory();
        Zssert.checkNonNull(category, "商品分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");

        // 旧值：用于不可修改字段校验（编码 / 上级分类）
        CategoryDTO exist = Optional.ofNullable(category.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "商品分类不存在");
        }

        // 上级分类：创建后不可修改（同 OrgServiceImpl）；新建时校验父分类存在
        Category parent = null;
        if (category.getId() == null) {
            if (category.getParentId() != null) {
                parent = getById(category.getParentId());
                Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级分类不存在");
            }
        } else {
            Zssert.check(Objects.equals(exist.getParentId(), category.getParentId()),
                    ResultCode.INVALID_PARAMS, "上级分类不能修改");
        }

        if (category.getId() == null) {
            // 编码：唯一；不传由系统生成
            if (category.getCode() != null) {
                Zssert.check(count(Wrappers.<Category>lambdaQuery()
                        .eq(Category::getCode, category.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "分类编码[{}]已存在", category.getCode());
            } else {
                category.setCode(IdWorker.getIdStr(Category.class));
            }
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
            save(category);
            // 自增 ID 落库后才知道自身 ID，回填含自身的 idPath：根节点 ;id;，子节点 父idPath + id;
            lambdaUpdate()
                    .eq(Category::getId, category.getId())
                    .set(Category::getIdPath,
                            (parent == null ? ";" : parent.getIdPath()) + category.getId() + ";")
                    .set(Category::getModifier, category.getModifier())
                    .set(Category::getModifierId, category.getModifierId())
                    .update();
        } else {
            // 编码创建后不可变（同表单约定）
            category.setCode(exist.getCode());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            if (MybatisPlusHelper.nonNullContent(category, "id")) {
                updateById(category);
            }
        }

        // 属性取值：ref 维度全量覆盖（分类维度，存于 goods_attr_ref）；attrs 为 null 表示不修改，空数组表示清空
        if (req.getAttrs() != null) {
            attrRefService.replaceRefs(REF_TYPE_CATEGORY, category.getId(), req.getAttrs(),
                    req.getOperator());
        }

        // 附件：ref 维度全量覆盖（直接存 goods_attachment）；attachments 为 null 表示不修改，空数组表示清空
        if (req.getAttachments() != null) {
            attachmentService.replaceByRef(REF_TYPE_CATEGORY, category.getId(),
                    req.getAttachments(), req.getOperator());
        }

        CategoryDTO upserted = list(ListReq.builder().id(category.getId()).needAttrs(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .category(upserted)
                .build();
    }

    @Override
    public IPage<CategoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("idPath__ASC", "priority__ASC"));
        }
        QueryWrapper<Category> wrapper = req.toQueryWrapper();
        IPage<Category> page = page(PageConverter.toMybatis(req, Category.class), wrapper);
        IPage<CategoryDTO> res = page.convert(beanConverter::fromCategory);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<CategoryDTO> list(ListReq req) {
        QueryWrapper<Category> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(Category::getIdPath).orderByAsc(Category::getPriority);
        }
        List<CategoryDTO> records = list(wrapper).stream()
                .map(beanConverter::fromCategory)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Category.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<CategoryDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Long> categoryIds = records.stream().map(CategoryDTO::getId).toList();
        // 属性取值：按需加载
        if (BooleanUtils.isTrue(req.getNeedAttrs())) {
            Map<Long, List<AttrRef>> refMap = attrRefService.listByRefs(REF_TYPE_CATEGORY, categoryIds);
            records.forEach(r -> {
                List<AttrRef> refs = refMap.getOrDefault(r.getId(), List.of());
                r.setAttrs(refs.stream()
                        .map(ar -> CategoryService.CategoryAttrValueDTO.builder()
                                .attrId(ar.getAttrId())
                                .attrCode(ar.getAttrCode())
                                .attrName(ar.getAttrName())
                                .attrValue(ar.getAttrValue())
                                .build())
                        .collect(Collectors.toList()));
            });
        }
        // 附件：按需加载
        if (BooleanUtils.isTrue(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments =
                    attachmentService.listByRefs(REF_TYPE_CATEGORY, categoryIds);
            records.forEach(e -> e.setAttachments(attachments.getOrDefault(e.getId(), List.of())));
        }
    }

    @Override
    public List<CategoryTreeNodeDTO> tree(TreeReq treeReq) {
        // direction 不为空：按 rootId 的 idPath 解析祖先链 / 子孙范围，再构建树
        if (treeReq.getDirection() != null) {
            Long rootId = treeReq.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            Category root = getById(rootId);
            Zssert.checkNonNull(root, ResultCode.INVALID_PARAMS, "商品分类不存在");
            // 祖先：idPath 即祖先链（含自身）；子孙：idPath 命中 ";rootId;" 片段
            Set<Long> ids = treeReq.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<Category>lambdaQuery()
                    .like(Category::getIdPath, ";" + rootId + ";")
                    .last("limit 10000")).stream()
                    .map(Category::getId)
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
        // 树查询需要一次性取全量节点，放宽行数上限避免子树断支（分类数据量小）
        if (treeReq.getLimitSize() == null) {
            treeReq.setLimitSize(10000);
        }
        // 转换器按实体参数映射，assemble 回填的 attrs / attachments 需手动带到树节点
        List<CategoryTreeNodeDTO> categories = list(treeReq).stream()
                .map(e -> {
                    CategoryTreeNodeDTO node = beanConverter.categoryToTreeNode(e);
                    node.setAttrs(e.getAttrs());
                    node.setAttachments(e.getAttachments());
                    return node;
                })
                .toList();
        // direction 模式为局部祖先链 / 子树，根节点按「parentId 不在集合中」自动识别
        List<CategoryTreeNodeDTO> tree = TreeUtils.buildTree(categories,
                treeReq.getDirection() == null ? treeReq.getRootId() : null);
        // 每层统一按 priority 升序（空值靠后）、id 升序
        TreeUtils.sortTree(tree, Comparator
                .comparing(Category::getPriority,
                        Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
                .thenComparing(Category::getId));
        return tree;
    }
}
