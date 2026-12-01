package io.zz.sns.im.processor.group;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class IsMemberGroupProcessor implements ImGroupProcessor {

    private final ImGroupSupport support;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.IS_MEMBER;
    }

    @Override
    public Object process(Object... args) {
        return support.joinedMember((Long) args[0], (Long) args[1]) != null;
    }
}
