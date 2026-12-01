package io.zz.sns.im.processor.group;

import io.zz.sns.im.processor.AbstractImProcessorRegistry;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ImGroupProcessorRegistry extends AbstractImProcessorRegistry<ImGroupAction, ImGroupProcessor> {

    public ImGroupProcessorRegistry(List<ImGroupProcessor> processors) {
        super(processors, ImGroupAction.class);
    }
}
