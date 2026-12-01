package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class PageMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final BeanConverter beanConverter;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.PAGE;
    }

    @Override
    public Object process(Object... args) {
        return page((ImMessageService.PageReq) args[0]);
    }

    public IPage<ImMessageService.MessageDTO> page(ImMessageService.PageReq req) {
        WebOperator operator = support.operator(req.getOperator());
        support.checkConversation(req.getConversationId(), operator);
        QueryWrapper<Message> wrapper = req.toQueryWrapper();
        support.applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        if (org.springframework.util.CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__ASC"));
        }
        IPage<ImMessageService.MessageDTO> result =
                messageMapper.selectPage(PageConverter.toMybatis(req, Message.class), wrapper)
                        .convert(beanConverter::fromMessage);
        support.assembleReadStatus(result.getRecords(), req.getConversationId(), operator.getOperatorId());
        return result;
    }
}
