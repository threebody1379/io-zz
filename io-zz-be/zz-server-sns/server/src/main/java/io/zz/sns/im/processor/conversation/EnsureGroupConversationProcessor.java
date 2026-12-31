package io.zz.sns.im.processor.conversation;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EnsureGroupConversationProcessor implements ImConversationProcessor {

    private final ImConversationMapper conversationMapper;
    private final BeanConverter beanConverter;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.ENSURE_GROUP;
    }

    @Override
    public Object process(Object... args) {
        return ensureGroup((Long) args[0], (WebOperator) args[1]);
    }

    public ImConversationService.ConversationDTO ensureGroup(Long groupId, WebOperator operator) {
        Zssert.notNull(groupId, ResultCode.INVALID_PARAMS, "群ID不能为空");
        Conversation exist = conversationMapper.selectOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getType, Conversation.Type.GROUP)
                .eq(Conversation::getGroupId, groupId)
                .last("limit 1"));
        if (exist != null) {
            return beanConverter.fromConversation(exist);
        }
        Conversation conversation = Conversation.builder()
                .type(Conversation.Type.GROUP)
                .accountA(0L)
                .accountB(0L)
                .groupId(groupId)
                .lastMessageId(0L)
                .tenantId(operator.getTenantId())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        conversationMapper.insert(conversation);
        return beanConverter.fromConversation(conversationMapper.selectById(conversation.getId()));
    }
}
