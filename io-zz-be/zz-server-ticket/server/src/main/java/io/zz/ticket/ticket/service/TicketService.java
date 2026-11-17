package io.zz.ticket.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.processor.TicketProcessor;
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
 * 工单服务：只读查询 + 动作统一分发。
 * <p>
 * 新增/更新、审批、认领、分派等所有写操作由 {@link #process(ProcessReq)} 按
 * {@link TicketProcessor.Action} 分发到对应 processor；请求/返回模型一律定义在 Service 接口内部，
 * Controller 只定义自己的 HTTP 请求体并 toProcessReq() 转换。
 */
public interface TicketService {

    IPage<TicketDTO> page(PageReq pageReq);

    List<TicketDTO> list(ListReq listReq);

    /** 判断工单是否存在（不加载 SLA 等关联数据） */
    boolean exists(Long id);

    /** 查询工单关联的流程实例进度（含审批任务流水） */
    FlowInstanceApi.InstanceResult flowProgress(Long id);

    /**
     * 动作统一入口：按 Action 加载工单后取对应处理器，处理器共用同一个 ProcessContext。
     * <p>
     * 所有动作在同一个事务内执行，处理器抛错整体回滚。
     */
    TicketProcessor.ProcessResult process(ProcessReq req);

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
     * 工单动作请求：所有动作共用一套入参。
     * <p>
     * 只有定位工单与分发动作需要的字段放在这里，各动作自己的业务参数统一放 {@link #params}，
     * 由处理器自行解析（新增动作不需要改请求模型）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 动作（必填） */
        TicketProcessor.Action action;
        /** 工单ID（按动作决定是否预加载；审批结果回写按 params 中的流程实例ID定位） */
        Long id;
        /** 动作参数：处理器按需解析 */
        Map<String, Object> params;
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
    class UpsertDTO {
        TicketDTO ticket;
        /** 建单时按类型自动分派是否失败；失败时工单保持待认领 */
        Boolean autoAssignFailed;
        /** 自动分派失败原因，供前端提示 */
        String autoAssignMessage;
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
