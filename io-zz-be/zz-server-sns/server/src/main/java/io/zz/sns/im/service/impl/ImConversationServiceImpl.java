package io.zz.sns.im.service.impl;

import io.zz.sns.im.processor.conversation.ImConversationAction;
import io.zz.sns.im.processor.conversation.ImConversationProcessorRegistry;
import io.zz.sns.im.service.ImConversationService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 会话服务门面：只保留接口签名与事务边界，具体操作由 {@link ImConversationProcessorRegistry} 路由到处理器。
 */
@Service
@RequiredArgsConstructor
public class ImConversationServiceImpl implements ImConversationService {

    private final ImConversationProcessorRegistry registry;

    @Override
    public List<ConversationDTO> list(ListReq req) {
        return registry.execute(ImConversationAction.LIST, req);
    }

    @Override
    public List<ConversationDTO> auditList(ListReq req) {
        return registry.execute(ImConversationAction.AUDIT_LIST, req);
    }

    @Override
    public ConversationDTO detail(Long id) {
        return registry.execute(ImConversationAction.DETAIL, id);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ConversationDTO ensurePrivate(Long peerAccountId, WebOperator operator) {
        return registry.execute(ImConversationAction.ENSURE_PRIVATE, peerAccountId, operator);
    }

    @Override
    public List<AccountOptionDTO> listAccountOptions(String keyword) {
        return registry.execute(ImConversationAction.LIST_ACCOUNT_OPTIONS, keyword);
    }

    @Override
    public AccountProfileDTO profile(Long accountId, WebOperator operator) {
        return registry.execute(ImConversationAction.PROFILE, accountId, operator);
    }

    @Override
    public Set<Long> onlineAccountIds(Long tenantId) {
        return registry.execute(ImConversationAction.ONLINE_ACCOUNT_IDS, tenantId);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ConversationDTO ensureGroup(Long groupId, WebOperator operator) {
        return registry.execute(ImConversationAction.ENSURE_GROUP, groupId, operator);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void touch(Long conversationId, Long messageId, LocalDateTime sendTime, WebOperator operator) {
        registry.execute(ImConversationAction.TOUCH, conversationId, messageId, sendTime, operator);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void markRead(Long conversationId, Long messageId, WebOperator operator) {
        registry.execute(ImConversationAction.MARK_READ, conversationId, messageId, operator);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void markUnread(Long conversationId, WebOperator operator) {
        registry.execute(ImConversationAction.MARK_UNREAD, conversationId, operator);
    }
}
