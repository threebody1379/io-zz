package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.dao.ImConversationReadMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.ConversationRead;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ImConversationServiceImpl extends ServiceImpl<ImConversationMapper, Conversation>
        implements ImConversationService {

    private final BeanConverter beanConverter;
    private final ImConversationReadMapper conversationReadMapper;

    @Override
    public List<ConversationDTO> list(ListReq req) {
        return list(req.toQueryWrapper()
                        .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromConversation).toList();
    }

    @Override
    public ConversationDTO detail(Long id) {
        Zssert.notNull(id, ResultCode.ENTITY_NOT_FOUND, "会话不存在");
        return beanConverter.fromConversation(one(id));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ConversationDTO ensurePrivate(Long peerAccountId, WebOperator operator) {
        Zssert.notNull(peerAccountId, ResultCode.INVALID_PARAMS, "对端账号不能为空");
        Zssert.notNull(operator.getOperatorId(), ResultCode.INVALID_PARAMS, "当前账号不能为空");
        long accountA = Math.min(operator.getOperatorId(), peerAccountId);
        long accountB = Math.max(operator.getOperatorId(), peerAccountId);
        Conversation exist = getOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getType, Conversation.Type.PRIVATE)
                .eq(Conversation::getAccountA, accountA)
                .eq(Conversation::getAccountB, accountB)
                .last("limit 1"));
        if (exist != null) {
            return beanConverter.fromConversation(exist);
        }
        Conversation conversation = Conversation.builder()
                .type(Conversation.Type.PRIVATE)
                .accountA(accountA)
                .accountB(accountB)
                .groupId(0L)
                .lastMessageId(0L)
                .tenantId(operator.getTenantId())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        save(conversation);
        return beanConverter.fromConversation(getById(conversation.getId()));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ConversationDTO ensureGroup(Long groupId, WebOperator operator) {
        Zssert.notNull(groupId, ResultCode.INVALID_PARAMS, "群ID不能为空");
        Conversation exist = getOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getType, Conversation.Type.GROUP)
                .eq(Conversation::getGroupId, groupId)
                .last("limit 1"));
        if (exist != null) {
            return beanConverter.fromConversation(exist);
        }
        Conversation conversation = Conversation.builder()
                .type(Conversation.Type.GROUP)
                .accountA(0L)
                .accountB(0L)
                .groupId(groupId)
                .lastMessageId(0L)
                .tenantId(operator.getTenantId())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        save(conversation);
        return beanConverter.fromConversation(getById(conversation.getId()));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void touch(Long conversationId, Long messageId, LocalDateTime sendTime, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Conversation conversation = one(conversationId);
        conversation.setLastMessageId(messageId);
        conversation.setLastMessageTime(sendTime);
        conversation.setModifierId(operator.getOperatorId());
        conversation.setModifier(operator.getOperatorName());
        MybatisPlusHelper.nonNullContent(conversation, "id");
        updateById(conversation);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void markRead(Long conversationId, Long messageId, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.notNull(messageId, ResultCode.INVALID_PARAMS, "消息ID不能为空");
        one(conversationId);
        WebOperator current = operator == null ? WebOperator.SYS : operator;
        ConversationRead exist = conversationReadMapper.selectOne(Wrappers.<ConversationRead>lambdaQuery()
                .eq(ConversationRead::getConversationId, conversationId)
                .eq(ConversationRead::getAccountId, current.getOperatorId())
                .last("limit 1"));
        if (exist == null) {
            conversationReadMapper.insert(ConversationRead.builder()
                    .conversationId(conversationId)
                    .accountId(current.getOperatorId())
                    .lastReadMessageId(messageId)
                    .creatorId(current.getOperatorId())
                    .creator(current.getOperatorName())
                    .build());
            return;
        }
        if (exist.getLastReadMessageId() == null || messageId > exist.getLastReadMessageId()) {
            exist.setLastReadMessageId(messageId);
        }
        exist.setModifierId(current.getOperatorId());
        exist.setModifier(current.getOperatorName());
        MybatisPlusHelper.nonNullContent(exist, "id");
        conversationReadMapper.updateById(exist);
    }

    private Conversation one(Long id) {
        Conversation conversation = getById(id);
        Zssert.notNull(conversation, ResultCode.ENTITY_NOT_FOUND, "会话不存在");
        return conversation;
    }
}
