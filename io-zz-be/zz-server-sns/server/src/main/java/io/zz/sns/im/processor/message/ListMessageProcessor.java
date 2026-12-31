package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ListMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final BeanConverter beanConverter;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.LIST;
    }

    @Override
    public Object process(Object... args) {
        return list((ImMessageService.ListReq) args[0]);
    }

    public List<ImMessageService.MessageDTO> list(ImMessageService.ListReq req) {
        WebOperator operator = support.operator(req.getOperator());
        support.checkConversation(req.getConversationId(), operator);
        QueryWrapper<Message> wrapper = req.toQueryWrapper();
        support.applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        List<ImMessageService.MessageDTO> result = messageMapper
                .selectList(wrapper.last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromMessage).toList();
        support.assembleReadStatus(result, req.getConversationId(), operator.getOperatorId());
        return result;
    }
}
