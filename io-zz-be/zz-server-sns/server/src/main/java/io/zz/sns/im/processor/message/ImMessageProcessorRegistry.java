package io.zz.sns.im.processor.message;

import io.zz.sns.im.processor.AbstractImProcessorRegistry;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ImMessageProcessorRegistry
        extends AbstractImProcessorRegistry<ImMessageAction, ImMessageProcessor> {

    public ImMessageProcessorRegistry(List<ImMessageProcessor> processors) {
        super(processors, ImMessageAction.class);
    }
}
