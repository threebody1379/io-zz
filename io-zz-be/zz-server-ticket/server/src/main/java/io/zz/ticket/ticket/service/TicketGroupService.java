package io.zz.ticket.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.ticket.ticket.entity.TicketGroup;
import io.zz.ticket.ticket.entity.TicketGroupItem;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 班组管理：班组 CRUD + 成员维护（成员为全量覆盖，支持一人多组）。
 * 请求/返回模型定义在接口内部，Controller 只定义 HTTP 请求体并 toReq() 转换。
 */
public interface TicketGroupService {

    IPage<GroupDTO> page(PageReq pageReq);

    List<GroupDTO> list(ListReq listReq);

    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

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

        /** 归属部门（uc_org.id） */
        Long orgId;
        /** 状态：ENABLE / DISABLE */
        EnableEnum status;

        @CriteriaField(ignore = true)
        Boolean needMembers;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<TicketGroup, Long>> orderByAsc;

        public QueryWrapper<TicketGroup> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, TicketGroup.class);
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
        TicketGroup group;

        /**
         * 成员全量覆盖（按 userId 去重）：
         * 传 null 表示不改动成员；传空集合表示清空成员；传集合表示以该集合替换全部成员。
         */
        List<TicketGroupItem> items;

        Set<TicketGroup.Feature> enableFeatures;
        Set<TicketGroup.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        GroupDTO group;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class GroupDTO extends TicketGroup {
        /** 班组成员（needMembers=true 时装配） */
        private List<TicketGroupItem> members;
    }
}
