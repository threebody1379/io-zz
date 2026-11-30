package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.iam.account.AccountApi;
import io.zz.sns.im.ImProperties;
import io.zz.sns.im.dao.ImMessageDeletionMapper;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.MessageDeletion;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImMessageDeletedPayload;
import io.zz.sns.im.event.inner.payload.ImMessageInsertedPayload;
import io.zz.sns.im.event.inner.payload.ImMessageRecalledPayload;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImGroupService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.sns.im.ws.ImSessionRegistry;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ImMessageServiceImpl extends ServiceImpl<ImMessageMapper, Message> implements ImMessageService {

    private static final int CMD_PRIVATE = 3;
    private static final int CMD_GROUP = 4;
    private static final int CMD_RECALL = 10;
    private static final long RECALL_WINDOW_SECONDS = 5L * 60;

    private final ImConversationService conversationService;
    private final ImGroupService groupService;
    private final ImMessageDeletionMapper deletionMapper;
    private final AccountApi accountApi;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;
    private final ImSessionRegistry sessionRegistry;
    private final ImProperties properties;

    @Override
    public IPage<MessageDTO> page(PageReq req) {
        checkConversation(req.getConversationId());
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        QueryWrapper<Message> wrapper = req.toQueryWrapper();
        applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        if (org.springframework.util.CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__ASC"));
        }
        return page(PageConverter.toMybatis(req, Message.class), wrapper)
                .convert(beanConverter::fromMessage);
    }

    @Override
    public List<MessageDTO> list(ListReq req) {
        checkConversation(req.getConversationId());
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        QueryWrapper<Message> wrapper = req.toQueryWrapper();
        applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        return list(wrapper.last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromMessage).toList();
    }

    @Override
    public List<MessageDTO> sync(SyncReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "同步请求不能为空");
        checkConversation(req.getConversationId());
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        QueryWrapper<Message> wrapper = Wrappers.<Message>query()
                .eq("conversation_id", req.getConversationId())
                .gt("id", req.getCursor() == null ? 0L : req.getCursor())
                .ge("send_time", LocalDateTime.now().minusDays(properties.getSyncDays()))
                .orderByAsc("id")
                .last("limit " + properties.getSyncCount());
        applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        return list(wrapper).stream().map(beanConverter::fromMessage).toList();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MessageDTO send(SendReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "发送消息不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.notNull(req.getMessageType(), ResultCode.INVALID_PARAMS, "消息类型不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        Conversation conversation = conversationService.detail(req.getConversationId());

        Long receiverId = req.getReceiverId();
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            Zssert.isTrue(operator.getOperatorId().equals(conversation.getAccountA())
                            || operator.getOperatorId().equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "当前账号不属于该会话");
            if (receiverId == null) {
                receiverId = operator.getOperatorId().equals(conversation.getAccountA())
                        ? conversation.getAccountB() : conversation.getAccountA();
            }
            Zssert.isTrue(receiverId.equals(conversation.getAccountA())
                            || receiverId.equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "接收者不属于该会话");
            List<AccountApi.AccountVO> peers = accountApi.list(
                    AccountApi.ListByIdsReq.builder().ids(Set.of(receiverId)).build());
            Zssert.checkNotEmpty(peers, ResultCode.ENTITY_NOT_FOUND, "接收账号不存在或不属于当前租户");
        } else {
            Zssert.isTrue(groupService.isMember(conversation.getGroupId(), operator.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "当前账号不在群内");
        }

        String clientMsgId = StringUtils.isBlank(req.getClientMsgId())
                ? UUID.randomUUID().toString().replace("-", "") : req.getClientMsgId();
        Message exist = getOne(Wrappers.<Message>lambdaQuery()
                .eq(Message::getTenantId, operator.getTenantId())
                .eq(Message::getSenderId, operator.getOperatorId())
                .eq(Message::getClientMsgId, clientMsgId)
                .last("limit 1"));
        if (exist != null) {
            return beanConverter.fromMessage(exist);
        }

        LocalDateTime now = LocalDateTime.now();
        Message message = Message.builder()
                .tenantId(operator.getTenantId())
                .conversationId(req.getConversationId())
                .senderId(operator.getOperatorId())
                .senderName(operator.getOperatorName())
                .receiverId(conversation.getType() == Conversation.Type.PRIVATE ? receiverId : 0L)
                .messageType(req.getMessageType())
                .content(req.getContent())
                .clientMsgId(clientMsgId)
                .sendTime(now)
                .ext(req.getExt())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        save(message);
        MessageDTO inserted = beanConverter.fromMessage(getById(message.getId()));
        conversationService.touch(req.getConversationId(), message.getId(), now, operator);
        eventProducer.send(ImEventCode.IM_MESSAGE_INSERTED,
                ImMessageInsertedPayload.builder().newValue(inserted).build());
        push(conversation, operator.getTenantId(),
                conversation.getType() == Conversation.Type.PRIVATE ? CMD_PRIVATE : CMD_GROUP,
                inserted);
        return inserted;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MessageDTO recall(RecallReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "撤回请求不能为空");
        Zssert.notNull(req.getMessageId(), ResultCode.INVALID_PARAMS, "消息ID不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        Message original = getById(req.getMessageId());
        Zssert.notNull(original, ResultCode.ENTITY_NOT_FOUND, "消息不存在");
        Zssert.isTrue(original.getSenderId().equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "只能撤回自己发送的消息");
        Zssert.isTrue(original.getSendTime() != null
                        && Duration.between(original.getSendTime(), LocalDateTime.now()).getSeconds()
                        <= RECALL_WINDOW_SECONDS,
                ResultCode.INVALID_PARAMS, "消息已超过 5 分钟，无法撤回");

        LocalDateTime now = LocalDateTime.now();
        String tip = operator.getOperatorName() + " 撤回了一条消息";
        Map<String, Object> ext = new HashMap<>();
        ext.put("recallOf", String.valueOf(original.getId()));
        ext.put("tip", tip);
        Message recall = Message.builder()
                .tenantId(operator.getTenantId())
                .conversationId(original.getConversationId())
                .senderId(operator.getOperatorId())
                .senderName(operator.getOperatorName())
                .receiverId(original.getReceiverId() == null ? 0L : original.getReceiverId())
                .messageType(Message.MsgType.RECALL)
                .content(tip)
                .clientMsgId(UUID.randomUUID().toString().replace("-", ""))
                .sendTime(now)
                .ext(ext)
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        save(recall);
        MessageDTO inserted = beanConverter.fromMessage(getById(recall.getId()));
        conversationService.touch(original.getConversationId(), recall.getId(), now, operator);
        eventProducer.send(ImEventCode.IM_MESSAGE_RECALLED,
                ImMessageRecalledPayload.builder().newValue(inserted).recallOf(original.getId()).build());
        Conversation conversation = conversationService.detail(original.getConversationId());
        push(conversation, operator.getTenantId(), CMD_RECALL, inserted);
        return inserted;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void delete(DeleteReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "删除请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.notNull(req.getDeleteType(), ResultCode.INVALID_PARAMS, "删除类型不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        conversationService.detail(req.getConversationId());
        MessageDeletion deletion = MessageDeletion.builder()
                .tenantId(operator.getTenantId())
                .conversationId(req.getConversationId())
                .accountId(operator.getOperatorId())
                .messageId(req.getMessageId() == null ? 0L : req.getMessageId())
                .deleteType(req.getDeleteType())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        deletionMapper.insert(deletion);
        eventProducer.send(ImEventCode.IM_MESSAGE_DELETED,
                ImMessageDeletedPayload.builder()
                        .conversationId(req.getConversationId())
                        .accountId(operator.getOperatorId())
                        .messageId(deletion.getMessageId())
                        .deleteType(req.getDeleteType())
                        .build());
    }

    /** 删除水位与被撤回的原消息对所有读取入口统一生效 */
    private void applyFilters(QueryWrapper<Message> wrapper, Long conversationId, Long accountId) {
        if (conversationId == null || accountId == null) {
            return;
        }
        List<MessageDeletion> deletions = deletionMapper.selectList(Wrappers.<MessageDeletion>lambdaQuery()
                .eq(MessageDeletion::getConversationId, conversationId)
                .eq(MessageDeletion::getAccountId, accountId));
        Long chatMax = deletions.stream()
                .filter(item -> item.getDeleteType() == MessageDeletion.DeleteType.CHAT)
                .map(MessageDeletion::getMessageId)
                .max(Long::compareTo)
                .orElse(null);
        if (chatMax != null) {
            wrapper.gt("id", chatMax);
        }
        Set<Long> deletedIds = deletions.stream()
                .filter(item -> item.getDeleteType() == MessageDeletion.DeleteType.MESSAGE)
                .map(MessageDeletion::getMessageId)
                .collect(Collectors.toSet());
        if (!deletedIds.isEmpty()) {
            wrapper.notIn("id", deletedIds);
        }
        Set<Long> recalledIds = recalledIds(conversationId);
        if (!recalledIds.isEmpty()) {
            wrapper.notIn("id", recalledIds);
        }
    }

    private Set<Long> recalledIds(Long conversationId) {
        return list(Wrappers.<Message>lambdaQuery()
                        .eq(Message::getConversationId, conversationId)
                        .eq(Message::getMessageType, Message.MsgType.RECALL)
                        .last("limit 10000"))
                .stream()
                .map(Message::getExt)
                .filter(ext -> ext != null && ext.get("recallOf") != null)
                .map(ext -> {
                    try {
                        return Long.valueOf(String.valueOf(ext.get("recallOf")));
                    } catch (NumberFormatException e) {
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private void push(Conversation conversation, Long tenantId, int cmd, MessageDTO message) {
        Set<Long> recipients;
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            recipients = Set.of(conversation.getAccountA(), conversation.getAccountB());
        } else {
            recipients = groupService.listMembers(conversation.getGroupId()).stream()
                    .map(ImGroupService.GroupMemberDTO::getAccountId)
                    .collect(Collectors.toSet());
        }
        sessionRegistry.push(tenantId, recipients, cmd, message);
    }

    private void checkConversation(Long conversationId) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        conversationService.detail(conversationId);
    }
}
