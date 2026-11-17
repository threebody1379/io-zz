package io.zz.ticket.ticket.service;

import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 工单 SLA 计时服务：创建时建档快照配置，状态动作挂钩重算，扫描任务判定等级变化。
 * <p>
 * SLA 档案独立于工单主档（{@link TicketSla}，一单一条）。暂停不改变 {@link Ticket.Status}，
 * 用 {@code TicketSla.pausedAt} 非空表达；恢复时把暂停时长累加到未完成的截止时间，保证“审批中 / 人工挂起”不计时。
 */
public interface TicketSlaService {

    /**
     * 创建工单时按分类 + 优先级匹配配置并构造档案（未落库，由调用方在工单入库后回填 ticketId 并保存）。
     *
     * @return 未匹配到配置时返回 null，表示该工单不启用 SLA
     */
    TicketSla init(Ticket ticket);

    /** 按工单查档案，未启用 SLA 时返回 null */
    TicketSla getByTicketId(Long ticketId);

    /** 批量查档案，供列表/详情批量回填，禁止在循环里单条查 */
    List<TicketSla> listByTicketIds(Collection<Long> ticketIds);

    /** 新建档案（工单创建时调用） */
    void saveSla(TicketSla sla);

    /** 更新档案（计时动作变更后调用） */
    void updateSla(TicketSla sla);

    /** 首次响应（claim 或指派到人） */
    void onRespond(TicketSla sla);

    /** 暂停计时（提交审批 / 人工挂起），幂等 */
    void onPause(TicketSla sla);

    /** 恢复计时（撤销审批 / 审批驳回 / 人工恢复），幂等 */
    void onResume(TicketSla sla);

    /** 工单进入终态：记录解决时间并判定达标/未达标 */
    void onResolve(TicketSla sla);

    /**
     * 判定当前 SLA 等级；仅在等级变化时返回变更，供扫描任务发事件（幂等）。
     * 等级已是 MET/MISSED 终态时返回 null。
     */
    LevelChange evaluate(Ticket ticket, TicketSla sla);

    @Data
    class LevelChange {
        Long ticketId;
        String ticketCode;
        TicketSla.Level oldLevel;
        TicketSla.Level newLevel;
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

        public LevelChange oldLevel(TicketSla.Level oldLevel) {
            this.oldLevel = oldLevel;
            return this;
        }

        public LevelChange newLevel(TicketSla.Level newLevel) {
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
