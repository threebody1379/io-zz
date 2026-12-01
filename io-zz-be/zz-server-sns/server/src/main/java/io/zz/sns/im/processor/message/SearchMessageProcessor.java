package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class SearchMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final BeanConverter beanConverter;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.SEARCH;
    }

    @Override
    public Object process(Object... args) {
        return search((ImMessageService.SearchReq) args[0]);
    }

    public List<ImMessageService.MessageDTO> search(ImMessageService.SearchReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "搜索请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        String keyword = StringUtils.trimToEmpty(req.getKeyword());
        if (keyword.isEmpty()) {
            return List.of();
        }
        WebOperator operator = support.operator(req.getOperator());
        support.checkConversation(req.getConversationId(), operator);
        int limit = Math.min(Optional.ofNullable(req.getLimitSize()).orElse(100), 200);
        QueryWrapper<Message> wrapper = Wrappers.<Message>query()
                .eq("conversation_id", req.getConversationId())
                .notIn("message_type", List.of(Message.MsgType.RECALL, Message.MsgType.SYSTEM))
                .and(item -> item.like("sender_name", keyword)
                        .or()
                        .apply("CAST(content AS CHAR) LIKE {0}", "%" + keyword + "%"))
                .orderByDesc("id")
                .last("limit " + limit);
        support.applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        return messageMapper.selectList(wrapper).stream().map(beanConverter::fromMessage).toList();
    }
}
