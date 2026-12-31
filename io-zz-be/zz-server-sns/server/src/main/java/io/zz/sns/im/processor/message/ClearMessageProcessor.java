package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.MessageDeletion;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImGroupService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ClearMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final ImConversationService conversationService;
    private final ImGroupService groupService;
    private final DeleteMessageProcessor deleteProcessor;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.CLEAR;
    }

    @Override
    public Object process(Object... args) {
        clear((ImMessageService.ClearReq) args[0]);
        return null;
    }

    public void clear(ImMessageService.ClearReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "清空请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        WebOperator operator = support.operator(req.getOperator());
        Conversation conversation = conversationService.detail(req.getConversationId());
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            Zssert.isTrue(operator.getOperatorId().equals(conversation.getAccountA())
                            || operator.getOperatorId().equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "无权清空该会话");
        } else {
            Zssert.isTrue(groupService.isMember(conversation.getGroupId(), operator.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "当前账号不在群内");
        }
        // 清空写的是「当前最大消息 ID」水位；空会话写 0，表示所有现存消息都不可见
        Message last = messageMapper.selectOne(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, req.getConversationId())
                .orderByDesc(Message::getId)
                .last("limit 1"));
        deleteProcessor.delete(ImMessageService.DeleteReq.builder()
                .conversationId(req.getConversationId())
                .messageId(last == null ? 0L : last.getId())
                .deleteType(MessageDeletion.DeleteType.CHAT)
                .operator(operator)
                .build());
    }
}
