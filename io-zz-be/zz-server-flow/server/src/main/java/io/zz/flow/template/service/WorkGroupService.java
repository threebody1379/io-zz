package io.zz.flow.template.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.template.entity.WorkGroup;
import io.zz.flow.template.entity.WorkGroupMember;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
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
 * 工作组（用户组）：流程设计器「审批人规则 = 工作组」的数据来源。
 * <p>
 * 组与成员由 flow 模块自行维护（不复用 iam 角色）：设计态把组ID写入 BPMN，
 * 运行期由 {@code WflowAssigneeExpression#usersOfGroups} 展开为候选用户。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface WorkGroupService {

    IPage<WorkGroupDTO> page(PageReq pageReq);

    List<WorkGroupDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 批量取「启用状态」工作组的成员人员ID（去重），供审批人表达式运行期解析。
     * <p>
     * 组不存在 / 已禁用 / 无成员时返回空集合，调用方按「公共待办」降级，不阻断流程流转。
     *
     * @param groupIds 工作组ID集合
     */
    List<Long> memberPersonIds(Set<Long> groupIds);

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
        // name 模糊查询：前端按名称搜索工作组
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Boolean needMembers;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<WorkGroup, Long>> orderByAsc;

        public QueryWrapper<WorkGroup> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, WorkGroup.class);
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
        WorkGroup group;

        /**
         * 成员全量覆盖（按 personId 去重）：
         * 传 null 表示不改动成员；传空集合表示清空成员；传集合表示以该集合替换全部成员。
         */
        List<WorkGroupMember> members;

        Set<WorkGroup.Feature> enableFeatures;
        Set<WorkGroup.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        WorkGroupDTO group;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class WorkGroupDTO extends WorkGroup {
        /**
         * 工作组成员（needMembers=true 时装配）
         */
        private List<WorkGroupMember> members;
    }
}
