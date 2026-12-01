package io.zz.sns.im.processor.conversation;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.dao.ImConversationReadMapper;
import io.zz.sns.im.dao.ImMessageDeletionMapper;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.ConversationRead;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.MessageDeletion;
import io.zz.sns.im.entity.content.RecallContent;
import io.zz.sns.im.service.ImConversationService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 会话处理器共用的实体读取与未读数计算能力 */
@Component
@RequiredArgsConstructor
public class ImConversationSupport {

    private final ImConversationMapper conversationMapper;
    private final ImConversationReadMapper conversationReadMapper;
    private final ImMessageMapper messageMapper;
    private final ImMessageDeletionMapper messageDeletionMapper;

    public Conversation one(Long id) {
        Zssert.notNull(id, ResultCode.ENTITY_NOT_FOUND, "会话不存在");
        Conversation conversation = conversationMapper.selectById(id);
        Zssert.notNull(conversation, ResultCode.ENTITY_NOT_FOUND, "会话不存在");
        return conversation;
    }

    public ConversationRead readRecord(Long conversationId, Long accountId) {
        if (conversationId == null || accountId == null) {
            return null;
        }
        return conversationReadMapper.selectOne(Wrappers.<ConversationRead>lambdaQuery()
                .eq(ConversationRead::getConversationId, conversationId)
                .eq(ConversationRead::getAccountId, accountId)
                .last("limit 1"));
    }

    /**
     * 未读公式：max(已读水位, CHAT 删除水位) 之后，排除自己发出、单条删除与撤回的消息；
     * 为避免大会话全表扫描，候选消息最多取 1000 条。
     */
    public int unreadCount(ImConversationService.ConversationDTO conversation, WebOperator operator) {
        Long accountId = operator.getOperatorId();
        Long conversationId = conversation.getId();
        if (accountId == null || conversationId == null) {
            return 0;
        }
        ConversationRead read = readRecord(conversationId, accountId);
        long cursor = read == null || read.getLastReadMessageId() == null
                ? 0L : read.getLastReadMessageId();

        List<MessageDeletion> deletions = messageDeletionMapper.selectList(
                Wrappers.<MessageDeletion>lambdaQuery()
                        .eq(MessageDeletion::getConversationId, conversationId)
                        .eq(MessageDeletion::getAccountId, accountId));
        long chatMax = deletions.stream()
                .filter(item -> item.getDeleteType() == MessageDeletion.DeleteType.CHAT)
                .map(MessageDeletion::getMessageId)
                .filter(Objects::nonNull)
                .max(Long::compareTo)
                .orElse(0L);
        Set<Long> deletedIds = deletions.stream()
                .filter(item -> item.getDeleteType() == MessageDeletion.DeleteType.MESSAGE)
                .map(MessageDeletion::getMessageId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        List<Message> candidates = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, conversationId)
                .gt(Message::getId, Math.max(cursor, chatMax))
                .ne(Message::getSenderId, accountId)
                .last("limit 1000"));
        Set<Long> recalledIds = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                        .eq(Message::getConversationId, conversationId)
                        .eq(Message::getMessageType, Message.MsgType.RECALL)
                        .last("limit 10000"))
                .stream()
                .map(Message::typedContent)
                .filter(RecallContent.class::isInstance)
                .map(RecallContent.class::cast)
                .map(RecallContent::getRecallOf)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return (int) candidates.stream()
                .filter(item -> !deletedIds.contains(item.getId()) && !recalledIds.contains(item.getId()))
                .count();
    }
}
