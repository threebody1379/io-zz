package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 工单 SLA 档案（与 {@link Ticket} 一对一，按 tenant_id + ticket_id 唯一）。
 * <p>
 * 配置快照 + 计时时钟 + 结果留痕集中在此：
 * <ul>
 *   <li>快照：创建工单时命中的配置值，后续改配置不影响存量；</li>
 *   <li>时钟：{@code respondDeadline} / {@code resolveDeadline}，暂停时顺延；</li>
 *   <li>结果：{@code respondTime} / {@code resolveTime} 与最终等级 {@code level}。</li>
 * </ul>
 * 暂停状态用 {@code pausedAt != null} 表达，不再借用 {@link Ticket.Feature} 特性位。
 * 未匹配到配置的工单不建档，{@code TicketDTO.sla} 为 null 即表示未启用 SLA。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket_sla", autoResultMap = true)
public class TicketSla extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 工单ID（ticket.id），一单一档 */
    private Long ticketId;

    /** 命中并快照的 SLA 配置ID（ticket_sla_config.id） */
    private Long configId;

    /** 等级：NORMAL/WARN/URGENT/BREACH/MET/MISSED */
    private Level level;

    /** 创建时快照的响应时限（分钟） */
    private Integer responseMinutes;

    /** 创建时快照的解决时限（分钟） */
    private Integer resolveMinutes;

    /** 创建时快照的预警阈值（百分比） */
    private Integer warnPercent;

    /** 创建时快照的升级阈值（百分比） */
    private Integer escalatePercent;

    /** 计时起点（工单创建时刻），用于反推阈值点与统计已消逝时长 */
    private LocalDateTime startTime;

    /** 首次响应截止时间（响应后保留用于统计） */
    private LocalDateTime respondDeadline;

    /** 解决截止时间 */
    private LocalDateTime resolveDeadline;

    /** 首次响应时间（claim 或指派到人） */
    private LocalDateTime respondTime;

    /** 解决时间（状态进入 RESOLVED/CLOSED） */
    private LocalDateTime resolveTime;

    /** 暂停开始时间；非空表示暂停中（审批中或人工挂起） */
    private LocalDateTime pausedAt;

    /** 累计暂停毫秒数 */
    private Long pausedMillis;

    /** SLA 等级（枚举名即存储值） */
    @Getter
    @AllArgsConstructor
    public enum Level {
        NORMAL("正常"),
        WARN("预警"),
        URGENT("升级"),
        BREACH("超时"),
        MET("达标"),
        MISSED("未达标"),
        ;

        private final String desc;
    }
}
