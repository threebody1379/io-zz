package io.zz.sns.external.entity;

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
 * 平台私信会话。
 * <p>
 * 消息本体 append-only 放 {@link Message}，会话只保留最近消息快照与未读水位：
 * 未读由 lastMessageTime 与 lastReadMessageId 推导，不在消息表维护可变 read_status。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_conversation", autoResultMap = true)
public class Conversation extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Account.Platform platform;

    /** 所属账号 sns_external_account.id */
    private Long accountId;

    /** 平台会话 ID */
    private String platformConversationId;

    /** 对端粉丝平台 ID */
    private String platformFanId;

    /** 最近一条消息摘要（快照，仅展示） */
    private String lastMessage;

    private LocalDateTime lastMessageTime;

    /** 最近已读消息的平台 ID，用于推导未读 */
    private String lastReadMessageId;

    private Integer unreadCount;

    private ConversationStatus status;

    @Getter
    @AllArgsConstructor
    public enum ConversationStatus {
        OPEN("进行中"),
        CLOSED("已关闭"),
        ;

        private final String desc;
    }
}
