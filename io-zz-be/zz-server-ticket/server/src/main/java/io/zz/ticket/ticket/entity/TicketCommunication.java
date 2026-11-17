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
 * 工单沟通记录（与 {@link Ticket} 一对多，按 tenant_id + ticket_id 检索）。
 * <p>
 * 记录工单处理过程中客服与客户之间的沟通往来：沟通方式、方向、内容、对方联系人与沟通时间。
 * 我方参与人由基类 {@code creator/creatorId} 表达（即录入人），不重复冗余 staff 字段。
 * 沟通发生时间用 {@code communicateTime}，与录入时间 {@code createTime} 区分；空表示录入即沟通。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket_communication", autoResultMap = true)
public class TicketCommunication extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 工单ID（ticket.id） */
    private Long ticketId;

    /** 沟通方式，见 {@link Type} */
    private Type type;

    /** 沟通方向，见 {@link Direction} */
    private Direction direction;

    /** 沟通内容 */
    private String content;

    /** 沟通对象（对方联系人） */
    private String contact;

    /** 沟通发生时间；空表示取创建时间 */
    private LocalDateTime communicateTime;

    /** 沟通方式枚举（枚举名即存储值） */
    @Getter
    @AllArgsConstructor
    public enum Type {
        PHONE("电话"),
        WECHAT("微信"),
        EMAIL("邮件"),
        SMS("短信"),
        IN_PERSON("当面"),
        OTHER("其他"),
        ;

        private final String desc;
    }

    /** 沟通方向枚举（枚举名即存储值） */
    @Getter
    @AllArgsConstructor
    public enum Direction {
        /** 客户发起（呼入） */
        IN("客户发起"),
        /** 客服发起（呼出） */
        OUT("客服发起"),
        ;

        private final String desc;
    }
}
