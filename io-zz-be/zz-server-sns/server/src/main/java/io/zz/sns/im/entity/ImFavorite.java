package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/** 内部 IM 收藏：按账号隔离，保存消息快照，原消息删除后仍可查看 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_favorite", autoResultMap = true)
public class ImFavorite extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 收藏人 IAM account_id */
    private Long accountId;

    /** 原消息 ID */
    private Long messageId;
    /** 原消息所属会话 ID */
    private Long conversationId;
    /** 原消息发送人账号 */
    private Long senderId;
    /** 原消息发送人姓名快照 */
    private String senderName;
    /** 原消息类型 */
    private Message.MsgType messageType;

    /** 消息内容快照，结构同 sns_im_message.content */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> content;

    /** 原消息发送时间快照 */
    private LocalDateTime sendTime;

    /** ENABLE / DISABLE，取消收藏置 DISABLE，历史记录保留 */
    private String status;
}
