package io.zz.sns.im.processor.conversation;

import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DetailConversationProcessor implements ImConversationProcessor {

    private final ImConversationSupport support;
    private final BeanConverter beanConverter;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.DETAIL;
    }

    @Override
    public Object process(Object... args) {
        return beanConverter.fromConversation(support.one((Long) args[0]));
    }
}
