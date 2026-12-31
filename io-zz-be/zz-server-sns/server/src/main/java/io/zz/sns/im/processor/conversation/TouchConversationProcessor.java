package io.zz.sns.im.processor.conversation;

import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class TouchConversationProcessor implements ImConversationProcessor {

    private final ImConversationMapper conversationMapper;
    private final ImConversationSupport support;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.TOUCH;
    }

    @Override
    public Object process(Object... args) {
        touch((Long) args[0], (Long) args[1], (LocalDateTime) args[2], (WebOperator) args[3]);
        return null;
    }

    public void touch(Long conversationId, Long messageId, LocalDateTime sendTime, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Conversation conversation = support.one(conversationId);
        conversation.setLastMessageId(messageId);
        conversation.setLastMessageTime(sendTime);
        conversation.setModifierId(operator.getOperatorId());
        conversation.setModifier(operator.getOperatorName());
        MybatisPlusHelper.nonNullContent(conversation, "id");
        conversationMapper.updateById(conversation);
    }
}
