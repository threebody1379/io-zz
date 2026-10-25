package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.CategoryMapper;
import io.zz.ecs.goods.entity.Category;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.ecs.goods.service.CategoryService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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
 * 3. 编辑时禁止把上级改为自身或后代（防环），上级变更后级联刷新整棵子树的 idPath。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl
        extends ServiceImpl<CategoryMapper, Category> implements CategoryService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Category category = req.getCategory();
        Zssert.checkNonNull(category, "商品分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");

        // 旧值：用于上级变更判断
        CategoryDTO exist = Optional.ofNullable(category.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "商品分类不存在");
        }

        // 上级分类：存在性校验；编辑且上级变更时禁止改为自身或后代（防环）
        Category parent = null;
        boolean parentChanged = !Objects.equals(
                Optional.ofNullable(exist).map(Category::getParentId).orElse(null),
                category.getParentId());
        if (category.getParentId() != null) {
            // 防环仅对编辑已有节点有意义（新建节点无后代）
            if (category.getId() != null && parentChanged) {
                Zssert.check(!category.getParentId().equals(category.getId()),
                        ResultCode.INVALID_PARAMS, "上级分类不能是自身");
                Zssert.check(!collectSubtreeIds(category.getId()).contains(category.getParentId()),
                        ResultCode.INVALID_PARAMS, "上级分类不能是自身的后代分类");
            }
            parent = getById(category.getParentId());
            Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级分类不存在");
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
            // idPath 含自身，save 之后拿到 id 再回填：根节点为 ;id;，子节点为 父idPath + id;
            String idPath = buildIdPath(parent, category.getId());
            lambdaUpdate()
                    .eq(Category::getId, category.getId())
                    .set(Category::getIdPath, idPath)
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
            if (parentChanged) {
                // updateById 默认忽略 null 字段，上级变更（含移回根节点）需显式落库
                String newIdPath = buildIdPath(parent, category.getId());
                lambdaUpdate()
                        .eq(Category::getId, category.getId())
                        .set(Category::getParentId, category.getParentId())
                        .set(Category::getIdPath, newIdPath)
                        .set(Category::getModifier, category.getModifier())
                        .set(Category::getModifierId, category.getModifierId())
                        .update();
                // 上级变更后级联刷新子树 idPath，保证层级路径一致
                refreshSubtreeIdPath(category.getId(), newIdPath, req.getOperator());
            }
        }

        CategoryDTO upserted = list(ListReq.builder().id(category.getId()).build())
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
        return page.convert(beanConverter::fromCategory);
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
        return list(wrapper).stream()
                .map(beanConverter::fromCategory)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Category.class, baseMapper, req.toQueryWrapper(), req.getStat());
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
        List<CategoryTreeNodeDTO> categories = list(treeReq).stream()
                .map(beanConverter::categoryToTreeNode)
                .toList();

        List<CategoryTreeNodeDTO> tree = TreeUtils.buildTree(categories,
                treeReq.getDirection() == null ? treeReq.getRootId() : null);
        sortTree(tree);
        return tree;
    }

    /**
     * 计算自身 idPath（分号包裹、含自身）：根节点为 ;id;，子节点为 父idPath + id;
     */
    private String buildIdPath(Category parent, Long selfId) {
        String parentPath = parent == null ? ";" : parent.getIdPath();
        return parentPath + selfId + ";";
    }

    /**
     * 收集节点自身及全部后代 ID（含自身），用于防环校验。
     * idPath 分号包裹且含自身，一次 like 即可命中整棵子树。
     */
    private Set<Long> collectSubtreeIds(Long rootId) {
        return list(Wrappers.<Category>lambdaQuery()
                .select(Category::getId)
                .like(Category::getIdPath, ";" + rootId + ";")
                .last("limit 10000")).stream()
                .map(Category::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 上级变更后，按新路径逐层刷新子孙节点 idPath（BFS 保证父先于子处理）
     *
     * @param movedId      被移动节点 ID
     * @param movedNewPath 被移动节点的新 idPath
     */
    private void refreshSubtreeIdPath(Long movedId, String movedNewPath, WebOperator operator) {
        Map<Long, String> newPaths = new HashMap<>();
        newPaths.put(movedId, movedNewPath);
        List<Long> levelIds = List.of(movedId);
        List<Category> updates = new ArrayList<>();
        while (!levelIds.isEmpty()) {
            List<Category> children = list(Wrappers.<Category>lambdaQuery()
                    .in(Category::getParentId, levelIds)
                    .last("limit 10000"));
            if (children.isEmpty()) {
                break;
            }
            List<Long> nextIds = new ArrayList<>();
            for (Category child : children) {
                String childPath = newPaths.get(child.getParentId()) + child.getId() + ";";
                newPaths.put(child.getId(), childPath);
                nextIds.add(child.getId());
                if (!childPath.equals(child.getIdPath())) {
                    updates.add(Category.builder()
                            .id(child.getId())
                            .idPath(childPath)
                            .modifier(operator.getOperatorName())
                            .modifierId(operator.getOperatorId())
                            .build());
                }
            }
            levelIds = nextIds;
        }
        if (!updates.isEmpty()) {
            updateBatchById(updates);
        }
    }

    /**
     * 树节点统一按 priority 升序（空值靠后）、id 升序排列
     */
    private void sortTree(List<CategoryTreeNodeDTO> nodes) {
        if (CollectionUtils.isEmpty(nodes)) {
            return;
        }
        nodes.sort(Comparator
                .comparing(Category::getPriority,
                        Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
                .thenComparing(Category::getId));
        nodes.forEach(e -> sortTree(e.getChildren()));
    }
}
