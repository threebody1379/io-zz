package io.zz.report.def.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.report.def.dao.ReportCategoryMapper;
import io.zz.report.def.entity.ReportCategory;
import io.zz.report.def.service.ReportBeanConverter;
import io.zz.report.def.service.ReportCategoryService;
import io.zz.support.common.enums.EnableEnum;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 报表分类（树形，运行时动态维护）维护。
 * <p>
 * 树形约束：
 * 1. parentId 指向上级分类，根节点为 null（前端上级下拉不选即为顶级分类）；
 * 2. idPath 记录祖先 id 链（分号分隔，不含自身），根节点为空串，便于按层级/子树检索；
 * 3. 编辑时禁止把上级改为自身或后代（防环），上级变更后级联刷新整棵子树的 idPath。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportCategoryServiceImpl
        extends ServiceImpl<ReportCategoryMapper, ReportCategory> implements ReportCategoryService {

    private final ReportBeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ReportCategory category = req.getCategory();
        Zssert.checkNonNull(category, "报表分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");

        // 旧值：用于上级变更判断与编码保持不变
        ReportCategoryDTO exist = Optional.ofNullable(category.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "报表分类不存在");
        }

        // 上级分类：存在性校验；编辑且上级变更时禁止改为自身或后代（防环）
        ReportCategory parent = null;
        boolean parentChanged = !Objects.equals(
                Optional.ofNullable(exist).map(ReportCategory::getParentId).orElse(null),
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

        // idPath 维护：自身路径 = 父级链路（根节点为空串）
        String newIdPath = parentPathOf(parent);

        if (exist == null) {
            // 编码：租户内唯一；不传由系统生成
            if (category.getCode() != null) {
                Zssert.check(count(Wrappers.<ReportCategory>lambdaQuery()
                        .eq(ReportCategory::getCode, category.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "分类编码[{}]已存在", category.getCode());
            } else {
                category.setCode(IdWorker.getIdStr(ReportCategory.class));
            }
            if (category.getPriority() == null) {
                category.setPriority(0);
            }
            if (category.getStatus() == null) {
                category.setStatus(EnableEnum.ENABLE);
            }
            category.setIdPath(newIdPath);
            category.setCreator(req.getOperator().getOperatorName());
            category.setCreatorId(req.getOperator().getOperatorId());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            save(category);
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
                lambdaUpdate()
                        .eq(ReportCategory::getId, category.getId())
                        .set(ReportCategory::getParentId, category.getParentId())
                        .set(ReportCategory::getIdPath, newIdPath)
                        .set(ReportCategory::getModifier, category.getModifier())
                        .set(ReportCategory::getModifierId, category.getModifierId())
                        .update();
                // 上级变更后级联刷新子树 idPath，保证层级路径一致
                refreshSubtreeIdPath(category.getId(), newIdPath, req.getOperator());
            }
        }

        ReportCategoryDTO upserted = list(ListReq.builder().id(category.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().category(upserted).build();
    }

    @Override
    public boolean exists(Long id) {
        return id != null && count(Wrappers.<ReportCategory>lambdaQuery()
                .eq(ReportCategory::getId, id)) > 0;
    }

    @Override
    public IPage<ReportCategoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ReportCategory> wrapper = req.toQueryWrapper();
        IPage<ReportCategory> page = page(PageConverter.toMybatis(req, ReportCategory.class), wrapper);
        return page.convert(beanConverter::fromCategory);
    }

    @Override
    public List<ReportCategoryDTO> list(ListReq req) {
        QueryWrapper<ReportCategory> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromCategory)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(ReportCategory.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public List<ReportCategoryTreeNodeDTO> tree(TreeReq treeReq) {
        // 树查询需要一次性取全量节点，放宽行数上限避免子树断支（分类数据量小）
        if (treeReq.getLimitSize() == null) {
            treeReq.setLimitSize(10000);
        }
        List<ReportCategoryTreeNodeDTO> categories = list(treeReq).stream()
                .map(beanConverter::categoryToTreeNode)
                .toList();

        List<ReportCategoryTreeNodeDTO> tree = TreeUtils.buildTree(categories, treeReq.getRootId());
        sortTree(tree);
        return tree;
    }

    /**
     * 计算父级链路路径（不含自身）：根节点为空串；父无路径时取父ID，否则为 父路径;父ID
     */
    private String parentPathOf(ReportCategory parent) {
        if (parent == null) {
            return "";
        }
        String parentIdPath = parent.getIdPath();
        return parentIdPath == null || parentIdPath.isEmpty()
                ? String.valueOf(parent.getId())
                : parentIdPath + ";" + parent.getId();
    }

    /**
     * 收集节点自身及全部后代 ID（含自身），用于防环校验
     */
    private Set<Long> collectSubtreeIds(Long rootId) {
        Set<Long> allIds = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>(List.of(rootId));
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            // 防御存量数据成环导致死循环
            if (!allIds.add(current)) {
                continue;
            }
            List<ReportCategory> children = list(Wrappers.<ReportCategory>lambdaQuery()
                    .select(ReportCategory::getId)
                    .eq(ReportCategory::getParentId, current)
                    .last("limit 10000"));
            children.forEach(e -> queue.add(e.getId()));
        }
        return allIds;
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
        List<ReportCategory> updates = new ArrayList<>();
        while (!levelIds.isEmpty()) {
            List<ReportCategory> children = list(Wrappers.<ReportCategory>lambdaQuery()
                    .in(ReportCategory::getParentId, levelIds)
                    .last("limit 10000"));
            if (children.isEmpty()) {
                break;
            }
            List<Long> nextIds = new ArrayList<>();
            for (ReportCategory child : children) {
                String parentPath = newPaths.get(child.getParentId());
                String childPath = (parentPath == null || parentPath.isEmpty())
                        ? String.valueOf(child.getParentId())
                        : parentPath + ";" + child.getParentId();
                newPaths.put(child.getId(), childPath);
                nextIds.add(child.getId());
                if (!childPath.equals(child.getIdPath())) {
                    updates.add(ReportCategory.builder()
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
    private void sortTree(List<ReportCategoryTreeNodeDTO> nodes) {
        if (CollectionUtils.isEmpty(nodes)) {
            return;
        }
        nodes.sort(Comparator
                .comparing(ReportCategory::getPriority,
                        Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
                .thenComparing(ReportCategory::getId));
        nodes.forEach(e -> sortTree(e.getChildren()));
    }
}
