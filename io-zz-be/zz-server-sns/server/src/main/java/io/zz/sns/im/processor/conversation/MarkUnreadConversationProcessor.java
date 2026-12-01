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
public class MarkUnreadConversationProcessor implements ImConversationProcessor {

    private final ImConversationReadMapper conversationReadMapper;
    private final ImConversationSupport support;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.MARK_UNREAD;
    }

    @Override
    public Object process(Object... args) {
        markUnread((Long) args[0], (WebOperator) args[1]);
        return null;
    }

    public void markUnread(Long conversationId, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        support.one(conversationId);
        WebOperator current = operator == null ? WebOperator.SYS : operator;
        ConversationRead exist = support.readRecord(conversationId, current.getOperatorId());
        if (exist == null) {
            return;
        }
        // 只回退到上一次推进前的水位，并立即清空旧值，避免重复标记未读导致反复回退
        long target = exist.getPreviousReadMessageId() == null ? 0L : exist.getPreviousReadMessageId();
        long currentRead = exist.getLastReadMessageId() == null ? 0L : exist.getLastReadMessageId();
        if (target >= currentRead) {
            return;
        }
        exist.setLastReadMessageId(target);
        exist.setPreviousReadMessageId(null);
        exist.setModifierId(current.getOperatorId());
        exist.setModifier(current.getOperatorName());
        MybatisPlusHelper.nonNullContent(exist, "id");
        conversationReadMapper.updateById(exist);
    }
}
