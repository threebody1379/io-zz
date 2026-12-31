package io.zz.sns.im.processor.conversation;

import io.zz.sns.im.processor.AbstractImProcessorRegistry;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ImConversationProcessorRegistry
        extends AbstractImProcessorRegistry<ImConversationAction, ImConversationProcessor> {

    public ImConversationProcessorRegistry(List<ImConversationProcessor> processors) {
        super(processors, ImConversationAction.class);
    }
}
