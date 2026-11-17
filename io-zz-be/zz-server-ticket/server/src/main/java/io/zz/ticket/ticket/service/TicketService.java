package io.zz.ticket.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface TicketService {

    IPage<TicketDTO> page(PageReq pageReq);

    List<TicketDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 提交结单/关单审批：发起 flow 流程实例，工单状态置为 APPROVING，记录流程实例ID与状态。
     * 仅当工单处于 PROCESSING 且尚未挂接流程时可提交。
     */
    ApprovalDTO submitApproval(SubmitApprovalReq req);

    /** 撤销审批：取消 flow 实例并将工单恢复为 PROCESSING */
    UpsertDTO cancelApproval(Long id, WebOperator operator);

    /** 查询工单关联的流程实例进度（含审批任务流水） */
    FlowInstanceApi.InstanceResult flowProgress(Long id);

    /** 拉取 flow 最新状态并回写工单（LOCAL 模式无 MQ 时的手动同步入口） */
    UpsertDTO syncFlowStatus(Long id);

    /**
     * 由 flow 终态事件调用：按流程实例ID反查工单，将审批结果映射回工单状态。
     * APPROVED → RESOLVED；REJECTED / CANCELLED → PROCESSING。
     */
    void applyFlowResult(Long instanceId, String flowStatus);

    /**
     * 认领：工单派到工作组后，由该组成员认领，回填处理人并把状态改为 PROCESSING。
     * 组成员通过 flow 的 WorkGroupApi 校验，仅启用组的成员可认领。
     */
    UpsertDTO claim(Long id, WebOperator operator);

    /**
     * 分派 / 转派：可指定处理人（assigneeId/assigneeName）或处理工作组（handleWorkGroupId/handleWorkGroupName）。
     * 指派到人 → PROCESSING；仅派到工作组 → PENDING（待认领）。
     */
    UpsertDTO assign(AssignReq req);

    /**
     * 自动分派：按策略从启用工作组中选择处理人，写入处理人并置 PROCESSING。
     * 仅处理未指派处理人的工单；已有处理人时请使用 {@link #assign(AssignReq)} 转派。
     */
    UpsertDTO autoAssign(AutoAssignReq req);

    /** 自动分派策略（可扩展） */
    enum AutoAssignStrategy {
        /** 从组内选择当前未完结工单最少的人；并列时按组成员顺序 */
        LEAST_LOAD,
    }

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

        /** 工单编号（精确匹配） */
        String code;

        /** 业务类型（精确匹配，如 ORDER） */
        String bizType;

        /** 业务单号（精确匹配，如订单号） */
        String bizNo;

        /** 标题（模糊匹配） */
        @CriteriaField(field = "title", operator = Operator.LIKE)
        String titleLike;

        /** 分类ID（精确匹配） */
        Long categoryId;

        /** 优先级代码（精确匹配） */
        String priority;

        /** 状态代码（精确匹配） */
        String status;

        /** SLA 等级（精确匹配）；等级已迁至 ticket_sla，走子查询过滤 */
        @CriteriaField(ignore = true)
        TicketSla.Level slaLevel;

        /** 处理人ID（精确匹配） */
        Long assigneeId;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Ticket, Long>> orderByAsc;

        public QueryWrapper<Ticket> toQueryWrapper() {
            QueryWrapper<Ticket> wrapper = QueryWrapperHelper.fromBean(this, Ticket.class);
            if (slaLevel != null) {
                wrapper.apply("id in (select ticket_id from ticket_sla where level = {0})", slaLevel.name());
            }
            return wrapper;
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
        Ticket ticket;

        Set<Ticket.Feature> enableFeatures;
        Set<Ticket.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SubmitApprovalReq {
        /** 工单ID */
        Long id;
        /** 流程模板ID（一般由工单分类/类型配置，前端传参或后台解析） */
        Long templateId;
        /** 随流程提交的表单数据（同步作为流程变量） */
        Map<String, Object> formData;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ApprovalDTO {
        /** 回写后的工单 */
        TicketDTO ticket;
        /** 发起的流程实例（含首个待办） */
        FlowInstanceApi.InstanceResult instance;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AssignReq {
        Long id;
        Long assigneeId;
        String assigneeName;
        Long handleWorkGroupId;
        String handleWorkGroupName;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AutoAssignReq {
        /** 工单ID */
        Long id;
        /** 工作组ID；不传时使用工单已有工作组 */
        Long handleWorkGroupId;
        /** 工作组名称快照；不传时使用工单已有名称 */
        String handleWorkGroupName;
        /** 分派策略，空值按 LEAST_LOAD 处理 */
        AutoAssignStrategy strategy;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        TicketDTO ticket;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class TicketDTO extends Ticket {
        /** SLA 档案（配置快照 + 截止时间 + 响应/解决时间 + 暂停）；null 表示未启用 SLA */
        private TicketSla sla;
    }
}
