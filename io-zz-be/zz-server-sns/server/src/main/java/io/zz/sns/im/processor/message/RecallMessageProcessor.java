package io.zz.sns.im.processor.message;

import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.content.RecallContent;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImMessageRecalledPayload;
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

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * 撤回：仅本人、5 分钟内可撤回；不修改原消息，而是追加 RECALL 提示消息，读取侧按 recallOf 过滤原消息。
 */
@Component
@RequiredArgsConstructor
public class RecallMessageProcessor implements ImMessageProcessor {

    private static final long RECALL_WINDOW_SECONDS = 5L * 60;

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final ImConversationService conversationService;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.RECALL;
    }

    @Override
    public Object process(Object... args) {
        return recall((ImMessageService.RecallReq) args[0]);
    }

    public ImMessageService.MessageDTO recall(ImMessageService.RecallReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "撤回请求不能为空");
        Zssert.notNull(req.getMessageId(), ResultCode.INVALID_PARAMS, "消息ID不能为空");
        WebOperator operator = support.operator(req.getOperator());
        Message original = messageMapper.selectById(req.getMessageId());
        Zssert.notNull(original, ResultCode.ENTITY_NOT_FOUND, "消息不存在");
        Zssert.isTrue(original.getSenderId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能撤回自己发送的消息");
        Zssert.isTrue(original.getSendTime() != null
                        && Duration.between(original.getSendTime(), LocalDateTime.now()).getSeconds()
                        <= RECALL_WINDOW_SECONDS,
                ResultCode.INVALID_PARAMS, "消息已超过 5 分钟，无法撤回");

        LocalDateTime now = LocalDateTime.now();
        String tip = operator.getOperatorName() + " 撤回了一条消息";
        RecallContent recallContent = new RecallContent(original.getId(), tip);
        recallContent.check();
        Map<String, Object> recallMap = JsonUtil.toMap(JsonUtil.toJsonString(recallContent));
        Message recall = Message.builder()
                .tenantId(operator.getTenantId())
                .conversationId(original.getConversationId())
                .senderId(operator.getOperatorId())
                .senderName(operator.getOperatorName())
                .receiverId(original.getReceiverId() == null ? 0L : original.getReceiverId())
                .messageType(Message.MsgType.RECALL)
                .content(recallMap)
                .clientMsgId(UUID.randomUUID().toString().replace("-", ""))
                .sendTime(now)
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        messageMapper.insert(recall);
        ImMessageService.MessageDTO inserted = beanConverter.fromMessage(messageMapper.selectById(recall.getId()));
        conversationService.touch(original.getConversationId(), recall.getId(), now, operator);
        eventProducer.send(ImEventCode.IM_MESSAGE_RECALLED,
                ImMessageRecalledPayload.builder().newValue(inserted).recallOf(original.getId()).build());
        Conversation conversation = conversationService.detail(original.getConversationId());
        support.push(conversation, operator.getTenantId(), ImMessageSupport.CMD_RECALL, inserted);
        return inserted;
    }
}
