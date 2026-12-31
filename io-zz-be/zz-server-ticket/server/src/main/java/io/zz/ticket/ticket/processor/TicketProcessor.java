package io.zz.ticket.ticket.processor;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.ticket.ticket.processor.impl.ApplyFlowResultProcessor;
import io.zz.ticket.ticket.processor.impl.AssignTicketProcessor;
import io.zz.ticket.ticket.processor.impl.AutoAssignTicketProcessor;
import io.zz.ticket.ticket.processor.impl.CancelApprovalProcessor;
import io.zz.ticket.ticket.processor.impl.ClaimTicketProcessor;
import io.zz.ticket.ticket.processor.impl.CreateTicketProcessor;
import io.zz.ticket.ticket.processor.impl.SubmitApprovalProcessor;
import io.zz.ticket.ticket.processor.impl.SyncFlowStatusProcessor;
import io.zz.ticket.ticket.service.TicketService;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.Optional;

/**
 * 工单动作处理器：每个 Action 一个 {@code @Component}，由 {@link TicketService#process} 按 Action 分发。
 * <p>
 * 范式与 flow 的 {@code io.zz.flow.instance.processor.instance.InstanceProcessor} 一致，只承载
 * 「外部主动发起 + 运行期回写」的动作：创建、提交/撤销审批、状态同步、认领、分派、自动分派；
 * 更新工单直接走 {@link TicketService#upsert(TicketService.UpsertReq)}，不经过处理器。
 * 分页 / 列表 / 统计 / 流程进度是只读查询，仍留在 {@link TicketService}；所有动作的落库口径
 * 收敛在 {@link TicketService#upsert(TicketService.UpsertReq)}（主档、SLA、沟通记录、审计与事件），
 * {@link AbstractTicketProcessor} 只保留自动分派与审批结果回写等公共编排。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>入口（process）负责校验请求、按 {@link Action#isLoadTicket()} 预加载工单与操作人；</li>
 *     <li>所有处理器共用 {@link ProcessContext}，整体运行在 process 的事务内；</li>
 *     <li>动作参数由处理器自己声明并解析（{@link ProcessContext#params(Class)}），新增动作不改公共请求模型；</li>
 *     <li>处理器抛异常表达失败，{@code success=false} 统一由入口转业务异常。</li>
 * </ul>
 */
public interface TicketProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 动作 */
        private Action action;
        /** 入口按 id 预加载的工单（CREATE / 审批结果回写不加载） */
        private TicketService.TicketDTO ticket;
        /** 动作参数：请求体原样传入，处理器按需解析自己关心的字段 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        /** 取入口预加载的工单；不需要预加载的动作不应调用本方法。 */
        public TicketService.TicketDTO requireTicket() {
            Zssert.checkNonNull(ticket, "工单不能为空");
            return ticket;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        /** 创建工单：类型默认值、SLA 建档、按类型自动分派；更新工单直接走 TicketService.upsert */
        CREATE("创建工单", CreateTicketProcessor.class, false),
        /** 提交结单审批：发起 flow 实例，工单置 APPROVING 并暂停 SLA */
        SUBMIT_APPROVAL("提交审批", SubmitApprovalProcessor.class, true),
        /** 撤销审批：取消 flow 实例，工单恢复 PROCESSING 并恢复 SLA */
        CANCEL_APPROVAL("撤销审批", CancelApprovalProcessor.class, true),
        /** 手动同步 flow 最新状态并回写工单（LOCAL 无 MQ 时使用） */
        SYNC_FLOW_STATUS("同步审批状态", SyncFlowStatusProcessor.class, true),
        /** flow 终态事件 / 手动同步共用的状态回写动作 */
        APPLY_FLOW_RESULT("回写审批结果", ApplyFlowResultProcessor.class, false),
        /** 工作组成员认领工单 */
        CLAIM("认领工单", ClaimTicketProcessor.class, true),
        /** 分派 / 转派到人或工作组 */
        ASSIGN("分派工单", AssignTicketProcessor.class, true),
        /** 从工作组按策略自动选择处理人 */
        AUTO_ASSIGN("自动分派", AutoAssignTicketProcessor.class, true),
        ;

        private final String desc;
        private final Class<? extends TicketProcessor> processor;
        /** 入口是否按 id 预加载工单 */
        private final boolean loadTicket;
    }

    /**
     * 动作统一返回：成功标识 + 提示 + 动作结果。
     * <p>
     * 各动作的返回模型（UpsertDTO / ApprovalDTO）差异较大，统一放 {@link #data}；
     * 既有 HTTP 端点通过 {@link #data(Class)} 取回强类型结果。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        /** 动作结果（各动作自己的 DTO） */
        private final Object data;

        public static ProcessResult success(Object data) {
            return ProcessResult.builder().success(true).data(data).build();
        }

        public static ProcessResult fail(String msg) {
            return ProcessResult.builder().success(false).msg(msg).build();
        }

        /** 按目标类型取动作结果：兼容端点与内部调用方复用。 */
        public <T> T data(Class<T> type) {
            Zssert.checkNonNull(type, "结果类型不能为空");
            return type.isInstance(data) ? type.cast(data) : JsonUtil.convert(data, type);
        }
    }
}
