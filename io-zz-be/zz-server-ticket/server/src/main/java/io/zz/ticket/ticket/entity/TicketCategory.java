package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 工单分类（树形，运行时动态维护），结构参考 {@code io.zz.report.def.entity.ReportCategory}。
 * <p>
 * 分类不再使用固定枚举：由使用方按业务分组自由维护，Ticket / TicketType / TicketSlaConfig
 * 均以 {@code categoryId} 引用本表。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket_category", autoResultMap = true)
public class TicketCategory extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分类编码（租户内唯一） */
    private String code;

    /** 分类名称 */
    private String name;

    /** 上级分类，根节点为 null */
    private Long parentId;

    /** id路径，分号分隔，记录祖先 id 链（不含自身） */
    private String idPath;

    /** 显示顺序 */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;
}
