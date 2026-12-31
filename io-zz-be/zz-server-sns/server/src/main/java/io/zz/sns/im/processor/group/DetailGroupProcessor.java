package io.zz.sns.im.processor.group;

import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DetailGroupProcessor implements ImGroupProcessor {

    private final ImGroupSupport support;
    private final BeanConverter beanConverter;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.DETAIL;
    }

    @Override
    public Object process(Object... args) {
        return beanConverter.fromGroup(support.one((Long) args[0]));
    }
}
