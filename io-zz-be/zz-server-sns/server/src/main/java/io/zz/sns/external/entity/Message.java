package io.zz.sns.external.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 平台消息明细（append-only）。
 * <p>
 * 无 tenant_id，继承 {@link InsertEntity}：可见性由父会话 / 父账号间接决定，
 * 以本表为入口的查询必须先经父会话确认归属。不设 read_status，
 * 已读水位在 {@link Conversation#getLastReadMessageId()} 维护；平台原始 payload 放基类 ext。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_message", autoResultMap = true)
public class Message extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Account.Platform platform;

    /** 所属账号 sns_external_account.id（冗余父账号 ID，便于按账号批量拉取） */
    private Long accountId;

    /** 所属会话 sns_external_conversation.id */
    private Long conversationId;

    /** 平台消息 ID，草稿 / 发送中可为空 */
    private String platformMessageId;

    private MessageDirection direction;

    private MessageType messageType;

    /** 对端粉丝平台 ID */
    private String platformFanId;

    private String content;

    /** 平台消息时间 */
    private LocalDateTime sendTime;

    @Getter
    @AllArgsConstructor
    public enum MessageDirection {
        IN("接收"),
        OUT("发送"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum MessageType {
        TEXT("文本"),
        IMAGE("图片"),
        VOICE("语音"),
        VIDEO("视频"),
        LINK("链接"),
        EVENT("事件"),
        OTHER("其它"),
        ;

        private final String desc;
    }
}
