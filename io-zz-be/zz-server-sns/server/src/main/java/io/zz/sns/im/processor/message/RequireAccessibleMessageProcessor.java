package io.zz.sns.im.processor.message;

import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RequireAccessibleMessageProcessor implements ImMessageProcessor {

    private final ImMessageSupport support;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.ACCESSIBLE;
    }

    @Override
    public Object process(Object... args) {
        return support.requireAccessible((Long) args[0], (WebOperator) args[1]);
    }
}
