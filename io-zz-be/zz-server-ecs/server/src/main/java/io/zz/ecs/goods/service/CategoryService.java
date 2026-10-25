package io.zz.ecs.goods.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.goods.entity.Category;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品分类（树形）查询与维护。
 * <p>
 * 分类为树形基础数据：parentId 指向上级分类（根节点为 null），idPath 记录祖先 id 链（分号包裹、含自身），
 * 便于按层级/子树检索；上级变更时级联刷新子树 idPath，并禁止将上级设置为自身或后代（防环）。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface CategoryService {

    IPage<CategoryDTO> page(PageReq pageReq);

    List<CategoryDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 分类树：一次性取全量节点（默认 limit 10000）后内存建树，按 priority/id 排序
     *
     * @param treeReq.rootId     根节点父ID（如 0 查顶层；null 时由 TreeUtils 自动识别全部根节点）
     * @param treeReq.direction  指定时按 rootId 取祖先 / 子孙，rootId 必填
     */
    List<CategoryTreeNodeDTO> tree(TreeReq treeReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;
        // name 模糊查询：前端按名称搜索分类
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        // 直属下级：按上级分类精确过滤
        Long parentId;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Category, Long>> orderByAsc;

        public QueryWrapper<Category> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Category.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    /**
     * 树查询条件继承 ListReq：rootId 指定根节点父ID；direction 非空时按 rootId 取祖先 / 子孙。
     * 只加字段不重复声明 builder，沿用父类 ListReq 的构造方式。
     */
    @Data
    class TreeReq extends ListReq {
        /**
         * 根节点父ID（如 0 查顶层；null 时由 TreeUtils 自动识别根节点）
         */
        @CriteriaField(ignore = true)
        Long rootId;

        /**
         * 根据rootId 查询该root的子孙或者祖先
         */
        @CriteriaField(ignore = true)
        TreeDirectionEnum direction;
    }

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Category category;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        CategoryDTO category;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class CategoryDTO extends Category {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class CategoryTreeNodeDTO extends Category
            implements TreeUtils.TreeNode<CategoryTreeNodeDTO, Long> {
        private List<CategoryTreeNodeDTO> children;
    }
}
