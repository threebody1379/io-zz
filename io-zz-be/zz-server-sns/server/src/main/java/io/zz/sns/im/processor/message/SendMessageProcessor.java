package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.iam.account.AccountApi;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImMessageInsertedPayload;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImConversationSettingService;
import io.zz.sns.im.service.ImGroupService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 发送消息：内容校验 → 单聊/群聊权限 → clientMsgId 幂等 → 引用快照 → append-only 落库 → 会话推进 → 事件与 WS 推送。
 */
@Component
@RequiredArgsConstructor
public class SendMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final ImConversationService conversationService;
    private final ImConversationSettingService settingService;
    private final ImGroupService groupService;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.SEND;
    }

    @Override
    public Object process(Object... args) {
        return send((ImMessageService.SendReq) args[0]);
    }

    public ImMessageService.MessageDTO send(ImMessageService.SendReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "发送消息不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.notNull(req.getMessageType(), ResultCode.INVALID_PARAMS, "消息类型不能为空");
        support.validateContent(req);
        WebOperator operator = support.operator(req.getOperator());
        Conversation conversation = conversationService.detail(req.getConversationId());

        Long receiverId = req.getReceiverId();
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            Zssert.isTrue(operator.getOperatorId().equals(conversation.getAccountA())
                            || operator.getOperatorId().equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "当前账号不属于该会话");
            // 单聊黑名单只校验发送方自己：拉黑后既不能发送，也收不到对方推送
            Zssert.isTrue(!settingService.isBlocked(req.getConversationId(), operator.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "你已将该用户加入黑名单，无法发送消息");
            if (receiverId == null) {
                receiverId = operator.getOperatorId().equals(conversation.getAccountA())
                        ? conversation.getAccountB() : conversation.getAccountA();
            }
            Zssert.isTrue(receiverId.equals(conversation.getAccountA())
                            || receiverId.equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "接收者不属于该会话");
            List<AccountApi.AccountVO> peers = support.accounts(Set.of(receiverId));
            Zssert.checkNotEmpty(peers, ResultCode.ENTITY_NOT_FOUND, "接收账号不存在或不属于当前租户");
        } else {
            groupService.checkSendable(conversation.getGroupId(), operator.getOperatorId());
        }

        // 幂等键按租户 + 发送人 + clientMsgId 唯一；重复请求直接返回原消息，不重复落库与推送
        String clientMsgId = StringUtils.isBlank(req.getClientMsgId())
                ? UUID.randomUUID().toString().replace("-", "") : req.getClientMsgId();
        Message exist = messageMapper.selectOne(Wrappers.<Message>lambdaQuery()
                .eq(Message::getTenantId, operator.getTenantId())
                .eq(Message::getSenderId, operator.getOperatorId())
                .eq(Message::getClientMsgId, clientMsgId)
                .last("limit 1"));
        if (exist != null) {
            return beanConverter.fromMessage(exist);
        }

        Map<String, Object> quote = req.getQuoteMessageId() == null ? null
                : support.buildQuote(req.getQuoteMessageId(), req.getConversationId(), operator);

        LocalDateTime now = LocalDateTime.now();
        Message message = Message.builder()
                .tenantId(operator.getTenantId())
                .conversationId(req.getConversationId())
                .senderId(operator.getOperatorId())
                .senderName(operator.getOperatorName())
                .receiverId(conversation.getType() == Conversation.Type.PRIVATE ? receiverId : 0L)
                .messageType(req.getMessageType())
                .content(req.getContent())
                .quote(quote)
                .clientMsgId(clientMsgId)
                .sendTime(now)
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        // 消息表 append-only：删除/撤回都通过旁路记录或新增提示消息表达，不更新原消息
        messageMapper.insert(message);
        ImMessageService.MessageDTO inserted = beanConverter.fromMessage(messageMapper.selectById(message.getId()));
        support.assembleReadStatus(List.of(inserted), req.getConversationId(), operator.getOperatorId());
        conversationService.touch(req.getConversationId(), message.getId(), now, operator);
        eventProducer.send(ImEventCode.IM_MESSAGE_INSERTED,
                ImMessageInsertedPayload.builder().newValue(inserted).build());
        support.push(conversation, operator.getTenantId(),
                conversation.getType() == Conversation.Type.PRIVATE
                        ? ImMessageSupport.CMD_PRIVATE : ImMessageSupport.CMD_GROUP,
                inserted);
        return inserted;
    }
}
