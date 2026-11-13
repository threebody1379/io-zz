package io.zz.flow.instance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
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
 * 流程审批任务（办理记录）服务：待办/已办查询与审批办理。
 * <p>
 * 审批办理（同意 / 驳回）以 Flowable 引擎推进或终止流程，并更新本表状态留痕；
 * 请求/返回模型一律定义在接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface InstanceTaskService {

    IPage<InstanceTaskDTO> page(PageReq pageReq);

    List<InstanceTaskDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 审批办理：同意（办结任务推进流程）/ 驳回（终止流程实例）。
     * <p>
     * 指定审批人的任务仅本人可办；公共待办（未指定审批人）任一登录用户可签收办理。
     * 同一 Flowable 任务的其余候选待办在办结后置为取消；流程走完时实例置为已通过，
     * 驳回时实例置为已驳回并取消其余待办。
     */
    ApproveDTO approve(ApproveReq approveReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 流程实例ID */
        Long instanceId;
        /** 任务状态 */
        InstanceTask.Status status;
        /** 办理动作 */
        InstanceTask.Action action;
        /** 审批人ID（精确匹配；不传则查全部，需配合 mine 使用） */
        @CriteriaField(ignore = true)
        Long assigneeId;
        /**
         * 是否只看“我的”：assignee = 当前用户，或公共待办（assignee 为空，任一用户可签收）。
         * <p>
         * 该语义是 OR 条件，无法用 @CriteriaField 表达，由 ServiceImpl 手工拼接（见实现）。
         */
        @CriteriaField(ignore = true)
        Boolean mine;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /** 是否装配流程实例摘要（列表/详情展示申请信息） */
        @CriteriaField(ignore = true)
        Boolean needInstance;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<InstanceTask, Long>> orderByAsc;

        public QueryWrapper<InstanceTask> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, InstanceTask.class);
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
    class ApproveReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 办理动作：APPROVED 同意 / REJECTED 驳回 */
        InstanceTask.Action action;
        /** 审批意见（驳回时建议填写） */
        String comment;
        /**
         * 办理人节点允许修改的表单字段值（字段编码 → 值）
         * @description 仅节点配置了 EDIT / REQUIRED 权限的字段生效，其余忽略；
         * 修改值合并进实例表单快照并写入流程变量，供后续条件分支使用
         */
        Map<String, Object> formData;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ApproveDTO {
        InstanceTaskDTO task;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class InstanceTaskDTO extends InstanceTask {

        /**
         * 所属流程实例摘要（needInstance=true 时装配，供列表/详情展示申请信息）
         */
        private InstanceService.InstanceDTO instance;

        /**
         * 当前节点的表单字段权限（仅待审批任务装配；办理人节点才有值）
         * @description 字段编码 → EDIT / REQUIRED / HIDDEN，未出现的字段为只读
         */
        private Map<String, String> formPermissions;

        public Set<InstanceTask.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(InstanceTask.Feature.values(), getFeature());
        }
    }
}
