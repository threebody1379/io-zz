package io.zz.ticket.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 工单 SLA 计时服务：创建时建档快照，状态动作通过 {@link #upsert(UpsertReq)} 一次落库，
 * 扫描任务判定等级变化。
 * <p>
 * SLA 档案独立于工单主档（{@link TicketSla}，一单一条）。暂停不改变 {@link Ticket.Status}，
 * 用 {@code TicketSla.pausedAt} 非空表达；恢复时把暂停时长累加到未完成的截止时间，保证“审批中 / 人工挂起”不计时。
 */
public interface TicketSlaService {

    /** 创建工单时按分类 + 优先级匹配配置并构造档案（未落库，由调用方经 upsert 保存）。 */
    TicketSla init(Ticket ticket);

    /**
     * 档案查询：单条按 {@link ListReq#getTicketId()}、批量按 {@link ListReq#getTicketIds()}，
     * 统一走本方法；未启用 SLA 的工单查不到档案，返回空列表。
     */
    List<TicketSla> list(ListReq req);

    /**
     * 新增 / 局部更新 SLA 档案（统一写入口）。
     * <p>
     * id 为空=新增（创建/修改人由服务补齐）；id 非空=局部更新，只写实体中非 null 字段；
     * 需要 CAS 条件或显式置空时传 {@link UpsertReq#getPatch()}，patch 里只声明 set / eq，
     * 服务统一补 id 条件与修改人。{@link UpsertReq#getActions()} 里的计时动作按顺序在写库前执行，
     * 避免调用方「改内存 → 再调 update」两步遗漏落库。
     *
     * @return 回查后的档案与本次是否真实写库
     */
    UpsertDTO upsert(UpsertReq req);

    /**
     * 判定当前 SLA 等级；仅在等级变化时返回变更，供扫描任务回写档案（幂等）。
     * 等级已是 MET/MISSED 终态时返回 null。
     */
    LevelChange evaluate(Ticket ticket, TicketSla sla);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        /** 工单ID（精确匹配）：单条查询用 */
        Long ticketId;
        /** 工单ID集合（IN）：批量回填用，field 指向实体属性名，由转换器映射为列名 */
        @CriteriaField(field = "ticketId", operator = Operator.IN)
        Set<Long> ticketIds;

        @CriteriaField(ignore = true)
        Integer limitSize;

        public QueryWrapper<TicketSla> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, TicketSla.class);
        }
    }

    /** SLA 计时动作：在 upsert 内部按序作用于档案，动作口径由服务统一维护。 */
    enum Action {
        /** 首次响应（认领 / 指派到人） */
        RESPOND,
        /** 暂停计时（提交审批 / 人工挂起） */
        PAUSE,
        /** 恢复计时（撤销审批 / 审批驳回 / 人工恢复） */
        RESUME,
        /** 工单进入终态：记录解决时间并判定达标/未达标 */
        RESOLVE,
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /** 待写入档案：id 为空=新增，非空=局部更新 */
        TicketSla sla;
        WebOperator operator;
        /** 写库前按顺序执行的计时动作，可为空 */
        List<Action> actions;
        /** 可选：CAS 条件 / 显式置空的局部更新 */
        Consumer<LambdaUpdateWrapper<TicketSla>> patch;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        TicketSla sla;
        boolean changed;
    }

    /**
     * SLA 档案对外 DTO：与 Category/Type 等子域保持一致，实体不出 Service 边界。
     */
    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class TicketSlaDTO extends TicketSla {
    }

    @Data
    class LevelChange {
        Long ticketId;
        String ticketCode;
        TicketSla.Level oldLevel;
        TicketSla.Level newLevel;
        LocalDateTime deadline;
        Long assigneePersonId;
        String assigneePersonName;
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

        public LevelChange assigneePersonId(Long assigneePersonId) {
            this.assigneePersonId = assigneePersonId;
            return this;
        }

        public LevelChange assigneePersonName(String assigneePersonName) {
            this.assigneePersonName = assigneePersonName;
            return this;
        }

        public LevelChange handleWorkGroupId(Long handleWorkGroupId) {
            this.handleWorkGroupId = handleWorkGroupId;
            return this;
        }
    }
}
