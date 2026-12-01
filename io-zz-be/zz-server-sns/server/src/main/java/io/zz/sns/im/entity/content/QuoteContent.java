package io.zz.sns.im.entity.content;

import io.zz.sns.im.entity.Message;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 引用消息快照：发送时由服务端按被引消息生成，随消息落到 sns_im_message.quote。
 * 只保存摘要而非完整内容，被引消息撤回 / 删除后仍可展示。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuoteContent implements IMessageContent {

    /** 被引用消息 ID */
    private Long messageId;

    /** 被引用消息发送人姓名快照 */
    private String senderName;

    /** 被引用消息类型 */
    private Message.MsgType messageType;

    /** 被引用消息摘要（文本正文 / 文件名 / 地址等） */
    private String summary;

    @Override
    public void check() {
        Zssert.notNull(messageId, ResultCode.INVALID_PARAMS, "引用消息ID不能为空");
        Zssert.notNull(messageType, ResultCode.INVALID_PARAMS, "引用消息类型不能为空");
    }
}
