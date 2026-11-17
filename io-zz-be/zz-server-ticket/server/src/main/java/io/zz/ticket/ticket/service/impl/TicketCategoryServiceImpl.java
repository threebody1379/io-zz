package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.ticket.ticket.dao.TicketCategoryMapper;
import io.zz.ticket.ticket.entity.TicketCategory;
import io.zz.ticket.ticket.service.TicketCategoryBeanConverter;
import io.zz.ticket.ticket.service.TicketCategoryService;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工单分类（树形，运行时动态维护）维护，逻辑参考 {@code ReportCategoryServiceImpl}。
 * <p>
 * 1. parentId 指向上级分类，根节点为 null；
 * 2. idPath 为分号包裹且含自身的祖先链（如 {@code ;1;2;}），上级变更后级联刷新子树；
 * 3. 编辑时禁止把上级改为自身或后代（防环）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketCategoryServiceImpl extends ServiceImpl<TicketCategoryMapper, TicketCategory>
        implements TicketCategoryService {

    private final TicketCategoryBeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        TicketCategory category = req.getCategory();
        Zssert.checkNonNull(category, "工单分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");

        TicketCategoryDTO exist = Optional.ofNullable(category.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "工单分类不存在");
        }

        TicketCategory parent = null;
        boolean parentChanged = !Objects.equals(
                Optional.ofNullable(exist).map(TicketCategory::getParentId).orElse(null),
                category.getParentId());
        if (category.getParentId() != null) {
            if (category.getId() != null && parentChanged) {
                Zssert.check(!category.getParentId().equals(category.getId()),
                        ResultCode.INVALID_PARAMS, "上级分类不能是自身");
                Zssert.check(!collectSubtreeIds(category.getId()).contains(category.getParentId()),
                        ResultCode.INVALID_PARAMS, "上级分类不能是自身的后代分类");
            }
            parent = getById(category.getParentId());
            Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级分类不存在");
        }
        String parentPath = parentPathOf(parent);

        if (exist == null) {
            if (category.getCode() != null) {
                Zssert.check(count(Wrappers.<TicketCategory>lambdaQuery()
                        .eq(TicketCategory::getCode, category.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "分类编码[{}]已存在", category.getCode());
            } else {
                category.setCode(IdWorker.getIdStr(TicketCategory.class));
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
            // idPath 含自身，需先拿到自增主键
            lambdaUpdate()
                    .eq(TicketCategory::getId, category.getId())
                    .set(TicketCategory::getIdPath, parentPath + category.getId() + ";")
                    .update();
        } else {
            category.setCode(exist.getCode());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            if (MybatisPlusHelper.nonNullContent(category, "id")) {
                updateById(category);
            }
            if (parentChanged) {
                // updateById 默认忽略 null 字段，上级变更（含移回根节点）需显式落库
                lambdaUpdate()
                        .eq(TicketCategory::getId, category.getId())
                        .set(TicketCategory::getParentId, category.getParentId())
                        .set(TicketCategory::getIdPath, parentPath + category.getId() + ";")
                        .set(TicketCategory::getModifier, category.getModifier())
                        .set(TicketCategory::getModifierId, category.getModifierId())
                        .update();
                refreshSubtreeIdPath(category.getId(), parentPath + category.getId() + ";",
                        req.getOperator());
            }
        }

        TicketCategoryDTO upserted = list(ListReq.builder().id(category.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().category(upserted).build();
    }

    @Override
    public boolean exists(Long id) {
        return id != null && count(Wrappers.<TicketCategory>lambdaQuery()
                .eq(TicketCategory::getId, id)
                .eq(TicketCategory::getStatus, EnableEnum.ENABLE)) > 0;
    }

    @Override
    public IPage<TicketCategoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("priority__ASC", "id__ASC"));
        }
        QueryWrapper<TicketCategory> wrapper = req.toQueryWrapper();
        IPage<TicketCategory> page = page(PageConverter.toMybatis(req, TicketCategory.class), wrapper);
        return page.convert(beanConverter::fromCategory);
    }

    @Override
    public List<TicketCategoryDTO> list(ListReq req) {
        QueryWrapper<TicketCategory> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream().map(beanConverter::fromCategory).collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(TicketCategory.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public List<TicketCategoryTreeNodeDTO> tree(TreeReq treeReq) {
        if (treeReq.getDirection() != null) {
            Long rootId = treeReq.getRootId();
            Zssert.checkNonNull(rootId, ResultCode.INVALID_PARAMS, "指定 direction 时 rootId 不能为空");
            TicketCategory root = getById(rootId);
            Zssert.checkNonNull(root, ResultCode.INVALID_PARAMS, "工单分类不存在");
            Set<Long> ids = treeReq.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<TicketCategory>lambdaQuery()
                            .like(TicketCategory::getIdPath, ";" + rootId + ";")
                            .last("limit 10000")).stream()
                            .map(TicketCategory::getId)
                            .collect(Collectors.toCollection(LinkedHashSet::new));
            ids.add(rootId);
            if (treeReq.getIds() != null) {
                ids.retainAll(treeReq.getIds());
            }
            if (ids.isEmpty()) {
                return List.of();
            }
            treeReq.setIds(ids);
        }
        if (treeReq.getLimitSize() == null) {
            treeReq.setLimitSize(10000);
        }
        List<TicketCategoryTreeNodeDTO> nodes = list(treeReq).stream()
                .map(beanConverter::categoryToTreeNode)
                .toList();
        List<TicketCategoryTreeNodeDTO> tree = TreeUtils.buildTree(nodes,
                treeReq.getDirection() == null ? treeReq.getRootId() : null);
        TreeUtils.sortTree(tree, Comparator
                .comparing(TicketCategory::getPriority,
                        Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
                .thenComparing(TicketCategory::getId));
        return tree;
    }

    /** 计算父级链路（分号包裹，不含自身）；根节点返回空串 */
    private String parentPathOf(TicketCategory parent) {
        if (parent == null) {
            return "";
        }
        String parentIdPath = parent.getIdPath();
        return parentIdPath == null || parentIdPath.isEmpty()
                ? ";" + parent.getId() + ";"
                : parentIdPath + parent.getId() + ";";
    }

    /** 收集节点自身及全部后代 ID（含自身），用于防环校验 */
    private Set<Long> collectSubtreeIds(Long rootId) {
        Set<Long> allIds = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>(List.of(rootId));
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (!allIds.add(current)) {
                continue;
            }
            list(Wrappers.<TicketCategory>lambdaQuery()
                    .select(TicketCategory::getId)
                    .eq(TicketCategory::getParentId, current)
                    .last("limit 10000")).forEach(e -> queue.add(e.getId()));
        }
        return allIds;
    }

    /** 上级变更后，按新路径逐层刷新子孙 idPath（BFS 保证父先于子处理） */
    private void refreshSubtreeIdPath(Long movedId, String movedNewPath, WebOperator operator) {
        Map<Long, String> newPaths = new HashMap<>();
        newPaths.put(movedId, movedNewPath);
        List<Long> levelIds = List.of(movedId);
        List<TicketCategory> updates = new ArrayList<>();
        while (!levelIds.isEmpty()) {
            List<TicketCategory> children = list(Wrappers.<TicketCategory>lambdaQuery()
                    .in(TicketCategory::getParentId, levelIds)
                    .last("limit 10000"));
            if (children.isEmpty()) {
                break;
            }
            List<Long> nextIds = new ArrayList<>();
            for (TicketCategory child : children) {
                String parentPath = newPaths.get(child.getParentId());
                String childPath = parentPath + child.getId() + ";";
                newPaths.put(child.getId(), childPath);
                nextIds.add(child.getId());
                if (!childPath.equals(child.getIdPath())) {
                    updates.add(TicketCategory.builder()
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
}
