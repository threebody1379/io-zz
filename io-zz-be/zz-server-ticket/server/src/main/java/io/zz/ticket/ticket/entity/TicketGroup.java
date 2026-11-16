package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 班组主档（需租户隔离，表含 tenant_id）。
 * <p>
 * 班组是工单域的业务分组（值班组 / 责任组 / 受理组），与 uc 组织树解耦：
 * {@code orgId} 仅作可选归属，成员多对多见 {@link TicketGroupItem}，因此支持「一人多班组」。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket_group", autoResultMap = true)
public class TicketGroup extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 班组编码（按租户唯一，创建后不可修改） */
    private String code;

    /** 班组名称 */
    private String name;

    /** 归属部门（uc_org.id，可选；为空表示纯自建班组，不绑组织架构） */
    private Long orgId;

    /** 归属部门名称快照 */
    private String orgName;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;
        private final long mask;
        private final String desc;
    }
}
