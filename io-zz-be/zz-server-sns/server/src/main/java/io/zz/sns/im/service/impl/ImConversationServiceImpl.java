package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.iam.account.AccountApi;
import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.dao.ImConversationReadMapper;
import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.dao.ImMessageDeletionMapper;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.ConversationRead;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.MessageDeletion;
import io.zz.sns.im.entity.content.RecallContent;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImConversationSettingService;
import io.zz.sns.im.ws.ImSessionRegistry;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ImConversationServiceImpl extends ServiceImpl<ImConversationMapper, Conversation>
        implements ImConversationService {

    private final BeanConverter beanConverter;
    private final ImConversationReadMapper conversationReadMapper;
    private final ImMessageMapper messageMapper;
    private final ImMessageDeletionMapper messageDeletionMapper;
    private final AccountApi accountApi;
    private final ImSessionRegistry sessionRegistry;
    private final ImConversationSettingService settingService;
    private final ImGroupMapper groupMapper;
    private final ImGroupMemberMapper groupMemberMapper;

    @Override
    public List<ConversationDTO> list(ListReq req) {
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        List<ConversationDTO> result = list(req.toQueryWrapper()
                        .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromConversation).toList();
        Set<Long> joinedGroupIds = groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                        .eq(GroupMember::getAccountId, operator.getOperatorId())
                        .eq(GroupMember::getStatus, GroupMember.Status.JOINED)
                        .last("limit 10000"))
                .stream().map(GroupMember::getGroupId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        // 退群 / 被移除后不再展示该群会话
        result = result.stream()
                .filter(item -> item.getType() != Conversation.Type.GROUP
                        || joinedGroupIds.contains(item.getGroupId()))
                .toList();
        result.forEach(item -> item.setUnreadCount(unreadCount(item, operator)));
        Map<Long, ImConversationSettingService.SettingDTO> settings = settingService.mapByConversationIds(
                result.stream().map(ConversationDTO::getId).toList(), operator.getOperatorId());
        Set<Long> groupIds = result.stream()
                .filter(item -> item.getType() == Conversation.Type.GROUP)
                .map(ConversationDTO::getGroupId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Group> groups = groupIds.isEmpty() ? Map.of()
                : groupMapper.selectBatchIds(groupIds).stream()
                        .collect(Collectors.toMap(Group::getId, item -> item, (a, b) -> a));
        Map<Long, GroupMember> myMembers = groupIds.isEmpty() ? Map.of()
                : groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                                .in(GroupMember::getGroupId, groupIds)
                                .eq(GroupMember::getAccountId, operator.getOperatorId())
                                .eq(GroupMember::getStatus, GroupMember.Status.JOINED))
                        .stream().collect(Collectors.toMap(GroupMember::getGroupId, item -> item, (a, b) -> a));
        result.forEach(item -> {
            ImConversationSettingService.SettingDTO setting = settings.get(item.getId());
            if (setting != null) {
                item.setMuted(setting.getMuted());
                item.setPinned(setting.getPinned());
                item.setBlocked(setting.getBlocked());
                item.setRemark(setting.getRemark());
            }
            if (item.getType() == Conversation.Type.GROUP) {
                Group group = groups.get(item.getGroupId());
                if (group != null) {
                    item.setGroupOwnerId(group.getOwnerId());
                    item.setGroupMuted(Boolean.TRUE.equals(group.getMuted()));
                }
                GroupMember mine = myMembers.get(item.getGroupId());
                if (mine != null) {
                    item.setMemberMuteUntil(mine.getMuteUntil());
                }
            }
        });
        return result;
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
        Zssert.isTrue(!peerAccountId.equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "不能与自己发起单聊");
        // AccountApi 经网关透传的 Zz-Account 被 IAM 租户插件过滤，查不到即表示跨租户或账号不存在
        Zssert.checkNotEmpty(
                accountApi.list(AccountApi.ListByIdsReq.builder().ids(Set.of(peerAccountId)).build()),
                ResultCode.ENTITY_NOT_FOUND, "对端账号不存在或不属于当前租户");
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
    public List<AccountOptionDTO> listAccountOptions(String keyword) {
        // ids 传空时 AccountApi.list 按当前租户返回最多 200 个账号（IAM 租户插件自动过滤）
        List<AccountApi.AccountVO> accounts = accountApi.list(
                AccountApi.ListByIdsReq.builder().build());
        String normalizedKeyword = StringUtils.trimToEmpty(keyword).toLowerCase();
        return accounts.stream()
                .filter(account -> normalizedKeyword.isEmpty()
                        || StringUtils.containsIgnoreCase(account.getAccountName(), normalizedKeyword)
                        || StringUtils.containsIgnoreCase(account.getNickName(), normalizedKeyword))
                .map(account -> AccountOptionDTO.builder()
                        .id(account.getId())
                        .accountName(account.getAccountName())
                        .nickName(account.getNickName())
                        .build())
                .toList();
    }

    @Override
    public AccountProfileDTO profile(Long accountId, WebOperator operator) {
        Zssert.notNull(accountId, ResultCode.INVALID_PARAMS, "账号不能为空");
        // AccountApi.list 经网关透传租户上下文，查不到即表示跨租户或账号不存在
        AccountApi.AccountVO account = accountApi.list(
                        AccountApi.ListByIdsReq.builder().ids(Set.of(accountId)).build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("账号不存在或不属于当前租户"));
        return AccountProfileDTO.builder()
                .id(account.getId())
                .accountName(account.getAccountName())
                .nickName(account.getNickName())
                .avatar(account.getAvatar())
                .status(account.getStatus())
                .orgId(account.getOrgId())
                .online(sessionRegistry.isOnline(operator == null ? null : operator.getTenantId(), accountId))
                .build();
    }

    @Override
    public Set<Long> onlineAccountIds(Long tenantId) {
        return sessionRegistry.onlineAccountIds(tenantId);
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
        ConversationRead exist = readRecord(conversationId, current.getOperatorId());
        if (exist == null) {
            conversationReadMapper.insert(ConversationRead.builder()
                    .conversationId(conversationId)
                    .accountId(current.getOperatorId())
                    .lastReadMessageId(messageId)
                    .previousReadMessageId(0L)
                    .creatorId(current.getOperatorId())
                    .creator(current.getOperatorName())
                    .build());
            return;
        }
        Long currentRead = exist.getLastReadMessageId();
        if (currentRead == null || messageId > currentRead) {
            // 只在真正推进时记录旧水位，供「撤销已读」精确回退
            exist.setPreviousReadMessageId(currentRead == null ? 0L : currentRead);
            exist.setLastReadMessageId(messageId);
        }
        exist.setModifierId(current.getOperatorId());
        exist.setModifier(current.getOperatorName());
        MybatisPlusHelper.nonNullContent(exist, "id");
        conversationReadMapper.updateById(exist);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void markUnread(Long conversationId, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        one(conversationId);
        WebOperator current = operator == null ? WebOperator.SYS : operator;
        ConversationRead exist = readRecord(conversationId, current.getOperatorId());
        if (exist == null) {
            return;
        }
        long target = exist.getPreviousReadMessageId() == null ? 0L : exist.getPreviousReadMessageId();
        long currentRead = exist.getLastReadMessageId() == null ? 0L : exist.getLastReadMessageId();
        if (target >= currentRead) {
            return;
        }
        exist.setLastReadMessageId(target);
        exist.setPreviousReadMessageId(null);
        exist.setModifierId(current.getOperatorId());
        exist.setModifier(current.getOperatorName());
        MybatisPlusHelper.nonNullContent(exist, "id");
        conversationReadMapper.updateById(exist);
    }

    private ConversationRead readRecord(Long conversationId, Long accountId) {
        if (conversationId == null || accountId == null) {
            return null;
        }
        return conversationReadMapper.selectOne(Wrappers.<ConversationRead>lambdaQuery()
                .eq(ConversationRead::getConversationId, conversationId)
                .eq(ConversationRead::getAccountId, accountId)
                .last("limit 1"));
    }

    /** 未读数：已读水位之后、排除自己发出 / 已删除 / 被撤回的消息 */
    private int unreadCount(ConversationDTO conversation, WebOperator operator) {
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

    private Conversation one(Long id) {
        Conversation conversation = getById(id);
        Zssert.notNull(conversation, ResultCode.ENTITY_NOT_FOUND, "会话不存在");
        return conversation;
    }
}
