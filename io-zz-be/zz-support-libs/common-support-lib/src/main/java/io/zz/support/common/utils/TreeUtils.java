package io.zz.support.common.utils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 通用树形工具，要求实体实现 {@link TreeNode} 接口
 * 约束：
 * 1. getId() 获取主键
 * 2. getParentId() 获取父主键
 * 3. setChildren(List<T>) 设置子节点
 * 4. getChildren() 获取子节点
 */
public class TreeUtils {

    /**
     * ID串拆解为 ID 集合（分号 / 逗号分隔，保持原有顺序、自动去重）
     * <p>
     * 如 idPath {@code ";1;2;"}、配置串 {@code "1,2"} → {@code [1, 2]}；
     * null / 空串返回空集合，非数字片段忽略。
     */
    public static Set<Long> pathToIds(String idPath) {
        Set<Long> ids = new LinkedHashSet<>();
        if (idPath == null || idPath.isBlank()) {
            return ids;
        }
        for (String part : idPath.split("[,;]")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.valueOf(trimmed));
            } catch (NumberFormatException ignored) {
                // 非数字片段忽略
            }
        }
        return ids;
    }

    /**
     * 构建树形结构（指定根节点父ID）
     * @param allNodes 全量原始节点集合
     * @param rootParentId 根节点父标识（0 / -1 / null 均可）
     * @return 顶层根节点树形列表
     */
    public static <T extends TreeNode<T, R>, R> List<T> buildTree(List<T> allNodes, R rootParentId) {
        if (allNodes == null || allNodes.isEmpty()) {
            return List.of();
        }
        if (rootParentId == null) {
            return buildTree(allNodes);
        }
        // 一次性分组：父ID -> 子节点列表，避免多次stream遍历
        Map<R, List<T>> parentChildMap = groupByParentId(allNodes);

        // 筛选根节点
        List<T> rootList = allNodes.stream()
                .filter(node -> rootParentId.equals(node.getParentId()))
                .collect(Collectors.toList());

        // 递归绑定子节点
        bindChildrenRecursive(rootList, parentChildMap);
        return rootList;
    }

    /**
     * 【新增】自动构建树形，无需指定根父ID，自动识别所有根节点
     * 判断规则：节点的 parentId 不存在于所有节点ID集合中，即为根节点
     * 支持多棵树并存（多个根节点）
     * @param allNodes 全量原始节点集合
     * @return 所有根节点组成的多棵树
     */
    public static <T extends TreeNode<T, R>, R> List<T> buildTree(List<T> allNodes) {
        if (allNodes == null || allNodes.isEmpty()) {
            return List.of();
        }
        Map<R, List<T>> parentChildMap = groupByParentId(allNodes);
        Set<R> allNodeIds = getAllNodeIdSet(allNodes);

        // 自动筛选根节点：parentId 不在所有节点ID里
        List<T> rootList = allNodes.stream()
                .filter(node -> !allNodeIds.contains(node.getParentId()))
                .collect(Collectors.toList());

        bindChildrenRecursive(rootList, parentChildMap);
        return rootList;
    }

    /**
     * 根据节点ID，获取从当前节点到根节点的完整链路（包含自身+所有上级）
     * @param allNodes 全量原始节点
     * @param targetId 目标节点ID
     * @param rootParentId 根节点父ID标识
     * @return 链路列表（根在前、目标节点在后）
     */
    public static <T extends TreeNode<T, R>, R> List<T> getTreePathToRoot(List<T> allNodes, R targetId, R rootParentId) {
        List<T> fullTree = buildTree(allNodes, rootParentId);
        T targetNode = findNodeById(fullTree, targetId);
        if (targetNode == null) {
            return new ArrayList<>();
        }

        List<T> path = new ArrayList<>();
        T curr = targetNode;
        path.add(curr);

        while (true) {
            R parentId = curr.getParentId();
            if (rootParentId.equals(parentId)) {
                break;
            }
            T parent = findNodeById(fullTree, parentId);
            if (parent == null) {
                break;
            }
            path.add(parent);
            curr = parent;
        }
        java.util.Collections.reverse(path);
        return path;
    }

    /**
     * 根据节点ID，获取该节点下完整子孙树（自身 + 所有层级子节点）
     * @param allNodes 全量原始节点
     * @param targetId 目标节点ID
     * @param rootParentId 根节点父ID标识
     * @return 仅包含目标节点一棵子树，无匹配返回空集合
     */
    public static <T extends TreeNode<T, R>, R> List<T> getDescendantTree(List<T> allNodes, R targetId, R rootParentId) {
        List<T> fullTree = buildTree(allNodes, rootParentId);
        T targetNode = findNodeById(fullTree, targetId);
        List<T> result = new ArrayList<>();
        if (targetNode != null) {
            result.add(targetNode);
        }
        return result;
    }

    /**
     * 递归排序整棵树：每一层节点都按同一比较器排序（如 priority 升序、id 升序）
     * <p>
     * 只调整顺序、不改变树结构；空树 / 空子集直接返回。
     */
    public static <T extends TreeNode<T, R>, R> void sortTree(List<T> treeList, Comparator<? super T> comparator) {
        if (treeList == null || treeList.isEmpty()) {
            return;
        }
        treeList.sort(comparator);
        for (T node : treeList) {
            List<T> children = node.getChildren();
            if (children != null && !children.isEmpty()) {
                sortTree(children, comparator);
            }
        }
    }

    /**
     * 树形扁平化：递归把整棵树转为一维平铺列表
     */
    public static <T extends TreeNode<T, R>, R> List<T> flatTree(List<T> treeList) {
        List<T> result = new ArrayList<>();
        if (treeList == null || treeList.isEmpty()) {
            return result;
        }
        for (T node : treeList) {
            result.add(node);
            List<T> children = node.getChildren();
            if (children != null && !children.isEmpty()) {
                result.addAll(flatTree(children));
            }
        }
        return result;
    }

    /**
     * 递归根据ID查找任意节点（整棵树深度遍历）
     */
    public static <T extends TreeNode<T, R>, R> T findNodeById(List<T> treeList, R id) {
        if (treeList == null || treeList.isEmpty() || id == null) {
            return null;
        }
        for (T node : treeList) {
            if (id.equals(node.getId())) {
                return node;
            }
            List<T> children = node.getChildren();
            if (children != null && !children.isEmpty()) {
                T target = findNodeById(children, id);
                if (target != null) {
                    return target;
                }
            }
        }
        return null;
    }

    // ==================== 私有工具方法 ====================

    /**
     * 将所有节点按 parentId 分组缓存，优化多次遍历性能
     */
    private static <T extends TreeNode<T, R>, R> Map<R, List<T>> groupByParentId(List<T> allNodes) {
        Map<R, List<T>> map = new HashMap<>(allNodes.size());
        for (T node : allNodes) {
            R pid = node.getParentId();
            map.computeIfAbsent(pid, k -> new ArrayList<>()).add(node);
        }
        return map;
    }

    /**
     * 获取所有节点ID集合，用于自动识别根节点
     */
    private static <T extends TreeNode<T, R>, R> Set<R> getAllNodeIdSet(List<T> allNodes) {
        Set<R> idSet = new HashSet<>(allNodes.size());
        for (T node : allNodes) {
            idSet.add(node.getId());
        }
        return idSet;
    }

    /**
     * 递归绑定子节点（基于预分组map，性能大幅提升）
     */
    private static <T extends TreeNode<T, R>, R> void bindChildrenRecursive(List<T> parentList, Map<R, List<T>> parentChildMap) {
        for (T parent : parentList) {
            List<T> children = parentChildMap.getOrDefault(parent.getId(), new ArrayList<>());
            parent.setChildren(children);
            if (!children.isEmpty()) {
                bindChildrenRecursive(children, parentChildMap);
            }
        }
    }

    /**
     * 树形实体统一接口，所有树形DTO/DO实现该接口
     * @param <T> 自身实体类型
     * @param <R> ID/父ID类型（Long/String/Integer）
     */
    public interface TreeNode<T, R> {
        R getId();
        R getParentId();
        List<T> getChildren();
        void setChildren(List<T> children);
    }
}
