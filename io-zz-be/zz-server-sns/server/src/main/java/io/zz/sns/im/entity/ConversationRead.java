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

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_conversation_read", autoResultMap = true)
public class ConversationRead extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;
    private Long accountId;
    private Long lastReadMessageId;
    /** 上次推进前的已读水位，用于「撤销已读 / 标记未读」回退 */
    private Long previousReadMessageId;
}
