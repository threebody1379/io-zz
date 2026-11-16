package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 班组成员（关联表，用户与班组多对多）。
 * <p>
 * 关联表不建 tenant_id 列，继承 {@link UpsertEntity}，可见性由父表 ticket_group 通过 groupId 隔离；
 * 因此一个用户可同时属于多个班组。用 @SuperBuilder(toBuilder = true) 便于 upsert 时填充操作人。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket_group_item", autoResultMap = true)
public class TicketGroupItem extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属班组ID（ticket_group.id） */
    private Long groupId;

    /** 成员用户ID（uc_user.id） */
    private Long userId;

    /** 成员姓名快照（列表/详情直接展示，避免跨服务取名） */
    private String userName;
}
