package io.zz.ticket.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.ticket.ticket.entity.TicketCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工单分类（树形，运行时动态维护）查询与维护，模型参考 {@code ReportCategoryService}。
 * <p>
 * parentId 指向上级分类（根节点为 null），idPath 为分号包裹且含自身的祖先链（如 {@code ;1;2;}），
 * 便于按层级/子树检索；上级变更时级联刷新子树 idPath，并禁止将上级设置为自身或后代（防环）。
 */
public interface TicketCategoryService {

    IPage<TicketCategoryDTO> page(PageReq pageReq);

    List<TicketCategoryDTO> list(ListReq listReq);

    /** 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组 */
    List<Map<String, Object>> stat(StatReq statReq);

    /** 分类树：默认取全量节点；direction 非空时按 rootId 取祖先链或子孙树 */
    List<TicketCategoryTreeNodeDTO> tree(TreeReq treeReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /** 判断分类是否存在（工单 / 类型 / SLA 引用校验用） */
    boolean exists(Long id);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        /** 直属下级：按上级分类精确过滤 */
        Long parentId;

        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<TicketCategory, Long>> orderByAsc;

        public QueryWrapper<TicketCategory> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, TicketCategory.class);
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

    /** 树查询条件继承 ListReq，支持 rootId + direction */
    @Data
    class TreeReq extends ListReq {
        @CriteriaField(ignore = true)
        Long rootId;

        @CriteriaField(ignore = true)
        TreeDirectionEnum direction;
    }

    /** 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述 */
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
        TicketCategory category;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        TicketCategoryDTO category;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class TicketCategoryDTO extends TicketCategory {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class TicketCategoryTreeNodeDTO extends TicketCategory
            implements TreeUtils.TreeNode<TicketCategoryTreeNodeDTO, Long> {
        private List<TicketCategoryTreeNodeDTO> children;
    }
}
