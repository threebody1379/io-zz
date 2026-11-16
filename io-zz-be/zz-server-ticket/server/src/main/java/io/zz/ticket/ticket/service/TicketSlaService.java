package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.Ticket;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单 SLA 计时服务：创建时快照配置，状态动作挂钩重算，扫描任务判定等级变化。
 * <p>
 * 暂停不改变 Ticket.Status，使用 {@link Ticket.Feature#SLA_PAUSED} 特性位；
 * 恢复时把暂停时长累加到未完成的截止时间，保证“审批中 / 人工挂起”不计时。
 */
public interface TicketSlaService {

    /** 创建工单时按分类 + 优先级匹配配置并初始化截止时间 */
    void init(Ticket ticket);

    /** 首次响应（claim 或指派到人） */
    void onRespond(Ticket ticket);

    /** 暂停计时（提交审批 / 人工挂起），幂等 */
    void onPause(Ticket ticket);

    /** 恢复计时（撤销审批 / 审批驳回 / 人工恢复），幂等 */
    void onResume(Ticket ticket);

    /** 工单进入终态：记录解决时间并判定达标/未达标 */
    void onResolve(Ticket ticket);

    /**
     * 判定当前 SLA 等级；仅在等级变化时返回变更，供扫描任务发事件（幂等）。
     */
    LevelChange evaluate(Ticket ticket);

    @Data
    class LevelChange {
        Long ticketId;
        String ticketCode;
        Ticket.SlaLevel oldLevel;
        Ticket.SlaLevel newLevel;
        LocalDateTime deadline;
        Long assigneeId;
        String assigneeName;
        Long handleWorkGroupId;

        public LevelChange ticketId(Long ticketId) {
            this.ticketId = ticketId;
            return this;
        }

        public LevelChange ticketCode(String ticketCode) {
            this.ticketCode = ticketCode;
            return this;
        }

        public LevelChange oldLevel(Ticket.SlaLevel oldLevel) {
            this.oldLevel = oldLevel;
            return this;
        }

        public LevelChange newLevel(Ticket.SlaLevel newLevel) {
            this.newLevel = newLevel;
            return this;
        }

        public LevelChange deadline(LocalDateTime deadline) {
            this.deadline = deadline;
            return this;
        }

        public LevelChange assigneeId(Long assigneeId) {
            this.assigneeId = assigneeId;
            return this;
        }

        public LevelChange assigneeName(String assigneeName) {
            this.assigneeName = assigneeName;
            return this;
        }

        public LevelChange handleWorkGroupId(Long handleWorkGroupId) {
            this.handleWorkGroupId = handleWorkGroupId;
            return this;
        }
    }
}
