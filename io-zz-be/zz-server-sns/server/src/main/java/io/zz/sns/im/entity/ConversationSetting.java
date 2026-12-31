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

/** 按账号隔离的会话个性化设置；群聊只允许 muted / pinned，blocked / remark 仅用于单聊。 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_conversation_setting", autoResultMap = true)
public class ConversationSetting extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属会话 ID */
    private Long conversationId;
    /** 设置归属账号（IAM account_id） */
    private Long accountId;
    /** 消息免打扰 */
    private Boolean muted;
    /** 置顶聊天 */
    private Boolean pinned;
    /** 加入黑名单（仅单聊，屏蔽对方消息推送并禁止自己发送） */
    private Boolean blocked;
    /** 会话备注（覆盖对端姓名展示） */
    private String remark;
}
