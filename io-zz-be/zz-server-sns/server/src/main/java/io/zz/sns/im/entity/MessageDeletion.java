package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/** 按账号隔离的消息删除记录；MESSAGE 为单条 ID 黑名单，CHAT 为会话水位，不物理删除消息。 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_message_deletion", autoResultMap = true)
public class MessageDeletion extends InsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属会话 ID */
    private Long conversationId;
    /** 删除操作归属账号（IAM account_id） */
    private Long accountId;
    /** MESSAGE 为被删消息 ID；CHAT 为删除水位，清空空会话时写 0 */
    private Long messageId;
    /** 删除粒度 */
    private DeleteType deleteType;

    @Getter
    @AllArgsConstructor
    public enum DeleteType {
        MESSAGE("按消息删除"),
        CHAT("按会话删除"),
        ;
        /** 展示文案 */
        private final String desc;
    }
}
