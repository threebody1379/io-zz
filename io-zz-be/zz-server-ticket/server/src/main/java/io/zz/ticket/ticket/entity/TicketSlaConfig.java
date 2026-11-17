package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * SLA 时限配置（需租户隔离，按分类 + 优先级匹配）。
 * <p>
 * 创建工单时把命中的配置快照到 ticket，后续改配置不影响存量工单。
 * categoryId / priority 允许为空作为兜底：精确匹配 → 仅分类 → 仅优先级 → 全默认。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket_sla_config", autoResultMap = true)
public class TicketSlaConfig extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 工单分类ID（ticket_category.id）；为空表示匹配所有分类 */
    private Long categoryId;

    /** 工单优先级；为空表示匹配所有优先级 */
    private Ticket.Priority priority;

    /** 首次响应时限（分钟） */
    private Integer responseMinutes;

    /** 解决时限（分钟） */
    private Integer resolveMinutes;

    /** 预警阈值（百分比，如 70） */
    private Integer warnPercent;

    /** 升级阈值（百分比，如 90） */
    private Integer escalatePercent;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;
}
