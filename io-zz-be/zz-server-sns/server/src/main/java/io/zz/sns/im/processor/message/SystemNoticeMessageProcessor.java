package io.zz.sns.im.processor.message;

import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.content.SystemContent;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImMessageInsertedPayload;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class SystemNoticeMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final ImConversationService conversationService;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.SYSTEM_NOTICE;
    }

    @Override
    public Object process(Object... args) {
        systemNotice((ImMessageService.SystemNoticeReq) args[0]);
        return null;
    }

    public void systemNotice(ImMessageService.SystemNoticeReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "系统提示请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Conversation conversation = conversationService.detail(req.getConversationId());
        Zssert.isTrue(conversation.getType() == Conversation.Type.GROUP,
                ResultCode.INVALID_PARAMS, "系统提示仅用于群聊");
        SystemContent content = new SystemContent(req.getTip());
        content.check();
        WebOperator operator = support.operator(req.getOperator());

        LocalDateTime now = LocalDateTime.now();
        Message message = Message.builder()
                .tenantId(operator.getTenantId())
                .conversationId(req.getConversationId())
                .senderId(0L)
                .senderName("系统")
                .receiverId(0L)
                .messageType(Message.MsgType.SYSTEM)
                .content(JsonUtil.toMap(JsonUtil.toJsonString(content)))
                .clientMsgId(UUID.randomUUID().toString().replace("-", ""))
                .sendTime(now)
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        messageMapper.insert(message);
        ImMessageService.MessageDTO inserted = beanConverter.fromMessage(messageMapper.selectById(message.getId()));
        conversationService.touch(req.getConversationId(), message.getId(), now, operator);
        eventProducer.send(ImEventCode.IM_MESSAGE_INSERTED,
                ImMessageInsertedPayload.builder().newValue(inserted).build());
        support.push(conversation, operator.getTenantId(), ImMessageSupport.CMD_SYSTEM, inserted);
    }
}
