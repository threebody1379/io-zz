package io.zz.sns.im.processor.conversation;

import io.zz.sns.im.dao.ImConversationReadMapper;
import io.zz.sns.im.entity.ConversationRead;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MarkReadConversationProcessor implements ImConversationProcessor {

    private final ImConversationReadMapper conversationReadMapper;
    private final ImConversationSupport support;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.MARK_READ;
    }

    @Override
    public Object process(Object... args) {
        markRead((Long) args[0], (Long) args[1], (WebOperator) args[2]);
        return null;
    }

    /**
     * 推进已读水位；只有水位真正前进时才保存旧值，供「标记未读」一次性回退。
     */
    public void markRead(Long conversationId, Long messageId, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.notNull(messageId, ResultCode.INVALID_PARAMS, "消息ID不能为空");
        support.one(conversationId);
        WebOperator current = operator == null ? WebOperator.SYS : operator;
        ConversationRead exist = support.readRecord(conversationId, current.getOperatorId());
        if (exist == null) {
            conversationReadMapper.insert(ConversationRead.builder()
                    .conversationId(conversationId)
                    .accountId(current.getOperatorId())
                    .lastReadMessageId(messageId)
                    .previousReadMessageId(0L)
                    .creatorId(current.getOperatorId())
                    .creator(current.getOperatorName())
                    .build());
            return;
        }
        Long currentRead = exist.getLastReadMessageId();
        if (currentRead == null || messageId > currentRead) {
            // 只在真正推进时记录旧水位，供「撤销已读」精确回退
            exist.setPreviousReadMessageId(currentRead == null ? 0L : currentRead);
            exist.setLastReadMessageId(messageId);
        }
        exist.setModifierId(current.getOperatorId());
        exist.setModifier(current.getOperatorName());
        MybatisPlusHelper.nonNullContent(exist, "id");
        conversationReadMapper.updateById(exist);
    }
}
