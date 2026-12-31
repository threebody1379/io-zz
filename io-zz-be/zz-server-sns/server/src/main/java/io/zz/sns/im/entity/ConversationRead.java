package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/** 每个账号在每个会话的已读水位；previousReadMessageId 支持「标记未读」一次性回退。 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_conversation_read", autoResultMap = true)
public class ConversationRead extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属会话 ID */
    private Long conversationId;
    /** 已读水位归属账号（IAM account_id） */
    private Long accountId;
    /** 已读到的最大消息 ID */
    private Long lastReadMessageId;
    /** 上次推进前的已读水位，用于「撤销已读 / 标记未读」回退 */
    private Long previousReadMessageId;
}
