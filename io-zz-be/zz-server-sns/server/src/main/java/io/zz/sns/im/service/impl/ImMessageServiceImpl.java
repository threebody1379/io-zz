package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.iam.account.AccountApi;
import io.zz.sns.im.ImProperties;
import io.zz.sns.im.dao.ImConversationReadMapper;
import io.zz.sns.im.dao.ImMessageDeletionMapper;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.ConversationRead;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.MessageDeletion;
import io.zz.sns.im.entity.content.AudioContent;
import io.zz.sns.im.entity.content.FileContent;
import io.zz.sns.im.entity.content.IMessageContent;
import io.zz.sns.im.entity.content.LinkContent;
import io.zz.sns.im.entity.content.LocationContent;
import io.zz.sns.im.entity.content.QuoteContent;
import io.zz.sns.im.entity.content.RecallContent;
import io.zz.sns.im.entity.content.SystemContent;
import io.zz.sns.im.entity.content.TextContent;
import io.zz.sns.im.entity.content.VideoContent;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImMessageDeletedPayload;
import io.zz.sns.im.event.inner.payload.ImMessageInsertedPayload;
import io.zz.sns.im.event.inner.payload.ImMessageRecalledPayload;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImConversationSettingService;
import io.zz.sns.im.service.ImGroupService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.sns.im.ws.ImSessionRegistry;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
    private static final int CMD_SYSTEM = 5;
    private static final int CMD_RECALL = 10;
    private static final long RECALL_WINDOW_SECONDS = 5L * 60;
    /** 单次转发上限，避免一次请求占用过多发送配额 */
    private static final int MAX_FORWARD_COUNT = 20;

    private final ImConversationService conversationService;
    private final ImConversationSettingService settingService;
    private final ImGroupService groupService;
    private final ImMessageDeletionMapper deletionMapper;
    private final ImConversationReadMapper conversationReadMapper;
    private final AccountApi accountApi;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;
    private final ImSessionRegistry sessionRegistry;
    private final ImProperties properties;

    @Override
    public IPage<MessageDTO> page(PageReq req) {
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        checkConversation(req.getConversationId(), operator);
        QueryWrapper<Message> wrapper = req.toQueryWrapper();
        applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        if (org.springframework.util.CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__ASC"));
        }
        IPage<MessageDTO> result = page(PageConverter.toMybatis(req, Message.class), wrapper)
                .convert(beanConverter::fromMessage);
        assembleReadStatus(result.getRecords(), req.getConversationId(), operator.getOperatorId());
        return result;
    }

    @Override
    public List<MessageDTO> list(ListReq req) {
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        checkConversation(req.getConversationId(), operator);
        QueryWrapper<Message> wrapper = req.toQueryWrapper();
        applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        List<MessageDTO> result = list(wrapper.last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromMessage).toList();
        assembleReadStatus(result, req.getConversationId(), operator.getOperatorId());
        return result;
    }

    @Override
    public List<MessageDTO> sync(SyncReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "同步请求不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        checkConversation(req.getConversationId(), operator);
        QueryWrapper<Message> wrapper = Wrappers.<Message>query()
                .eq("conversation_id", req.getConversationId())
                .gt("id", req.getCursor() == null ? 0L : req.getCursor())
                .ge("send_time", LocalDateTime.now().minusDays(properties.getSyncDays()))
                .orderByAsc("id")
                .last("limit " + properties.getSyncCount());
        applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        List<MessageDTO> result = list(wrapper).stream().map(beanConverter::fromMessage).toList();
        assembleReadStatus(result, req.getConversationId(), operator.getOperatorId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MessageDTO send(SendReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "发送消息不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.notNull(req.getMessageType(), ResultCode.INVALID_PARAMS, "消息类型不能为空");
        validateContent(req);
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        Conversation conversation = conversationService.detail(req.getConversationId());

        Long receiverId = req.getReceiverId();
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            Zssert.isTrue(operator.getOperatorId().equals(conversation.getAccountA())
                            || operator.getOperatorId().equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "当前账号不属于该会话");
            Zssert.isTrue(!settingService.isBlocked(req.getConversationId(), operator.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "你已将该用户加入黑名单，无法发送消息");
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
            groupService.checkSendable(conversation.getGroupId(), operator.getOperatorId());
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

        Map<String, Object> quote = req.getQuoteMessageId() == null ? null
                : buildQuote(req.getQuoteMessageId(), req.getConversationId(), operator);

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
        save(message);
        MessageDTO inserted = beanConverter.fromMessage(getById(message.getId()));
        assembleReadStatus(List.of(inserted), req.getConversationId(), operator.getOperatorId());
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
    public List<MessageDTO> forward(ForwardReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "转发请求不能为空");
        Zssert.notNull(req.getTargetConversationId(), ResultCode.INVALID_PARAMS, "目标会话ID不能为空");
        Zssert.checkNotEmpty(req.getMessageIds(), ResultCode.INVALID_PARAMS, "请选择要转发的消息");
        Zssert.isTrue(req.getMessageIds().size() <= MAX_FORWARD_COUNT,
                ResultCode.INVALID_PARAMS, "单次最多转发 20 条消息");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        // 先校验所有源消息可见，避免部分成功
        List<MessageDTO> sources = req.getMessageIds().stream().distinct()
                .map(id -> requireAccessible(id, operator))
                .toList();
        List<MessageDTO> result = new ArrayList<>(sources.size());
        for (MessageDTO source : sources) {
            Zssert.isTrue(source.getMessageType() != null && source.getMessageType().sendable(),
                    ResultCode.INVALID_PARAMS, "系统消息不支持转发");
            Map<String, Object> content = source.getContent() == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(source.getContent());
            content.put("forwardFrom", source.getSenderName());
            result.add(send(SendReq.builder()
                    .conversationId(req.getTargetConversationId())
                    .receiverId(req.getReceiverId())
                    .messageType(source.getMessageType())
                    .content(content)
                    .clientMsgId(UUID.randomUUID().toString().replace("-", ""))
                    .operator(operator)
                    .build()));
        }
        return result;
    }

    @Override
    public MessageDTO requireAccessible(Long messageId, WebOperator operator) {
        Zssert.notNull(messageId, ResultCode.INVALID_PARAMS, "消息ID不能为空");
        WebOperator current = operator == null ? WebOperator.SYS : operator;
        Message original = getById(messageId);
        Zssert.notNull(original, ResultCode.ENTITY_NOT_FOUND, "消息不存在");
        Conversation conversation = conversationService.detail(original.getConversationId());
        if (conversation.getType() == Conversation.Type.GROUP) {
            Zssert.isTrue(groupService.isMember(conversation.getGroupId(), current.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "无权访问该消息");
        } else {
            Zssert.isTrue(current.getOperatorId().equals(conversation.getAccountA())
                            || current.getOperatorId().equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "无权访问该消息");
        }
        List<MessageDTO> visible = list(ListReq.builder()
                .id(messageId)
                .conversationId(original.getConversationId())
                .operator(current)
                .build());
        Zssert.checkNotEmpty(visible, ResultCode.ENTITY_NOT_FOUND, "消息不存在或已被删除/撤回");
        return visible.getFirst();
    }

    /** 引用只允许同会话消息，快照由服务端生成，避免客户端伪造引用内容 */
    private Map<String, Object> buildQuote(Long quotedId, Long conversationId, WebOperator operator) {
        MessageDTO quoted = requireAccessible(quotedId, operator);
        Zssert.isTrue(conversationId.equals(quoted.getConversationId()),
                ResultCode.INVALID_PARAMS, "只能引用同一会话的消息");
        Zssert.isTrue(quoted.getMessageType() != null && quoted.getMessageType().sendable(),
                ResultCode.INVALID_PARAMS, "系统消息不支持引用");
        QuoteContent quote = new QuoteContent(quoted.getId(), quoted.getSenderName(),
                quoted.getMessageType(), summaryOf(quoted));
        quote.check();
        return JsonUtil.toMap(JsonUtil.toJsonString(quote));
    }

    /** 引用/收藏只需摘要：文本取正文，文件取文件名，其余带类型前缀 */
    private String summaryOf(Message message) {
        IMessageContent content = message.typedContent();
        if (content instanceof TextContent text) {
            return org.apache.commons.lang3.StringUtils.abbreviate(text.getText(), 200);
        }
        if (content instanceof FileContent file) {
            String name = org.apache.commons.lang3.StringUtils.defaultIfBlank(
                    file.getFileName(), file.getFileKey());
            String prefix = switch (message.getMessageType()) {
                case IMAGE -> "[图片]";
                case AUDIO -> "[语音]";
                case VIDEO -> "[视频]";
                default -> "[文件]";
            };
            return prefix + " " + org.apache.commons.lang3.StringUtils.abbreviate(name, 180);
        }
        if (content instanceof LinkContent link) {
            return "[链接] " + org.apache.commons.lang3.StringUtils.abbreviate(
                    org.apache.commons.lang3.StringUtils.defaultIfBlank(link.getTitle(), link.getUrl()), 190);
        }
        if (content instanceof LocationContent location) {
            return "[位置] " + org.apache.commons.lang3.StringUtils.abbreviate(location.getAddress(), 190);
        }
        if (content instanceof AudioContent || content instanceof VideoContent) {
            return "[" + message.getMessageType().getDesc() + "]";
        }
        return "[" + (message.getMessageType() == null ? "消息" : message.getMessageType().getDesc()) + "]";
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

    @Override
    public List<MessageDTO> search(SearchReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "搜索请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        String keyword = StringUtils.trimToEmpty(req.getKeyword());
        if (keyword.isEmpty()) {
            return List.of();
        }
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        checkConversation(req.getConversationId(), operator);
        int limit = Math.min(Optional.ofNullable(req.getLimitSize()).orElse(100), 200);
        QueryWrapper<Message> wrapper = Wrappers.<Message>query()
                .eq("conversation_id", req.getConversationId())
                .notIn("message_type", List.of(Message.MsgType.RECALL, Message.MsgType.SYSTEM))
                .and(item -> item.like("sender_name", keyword)
                        .or()
                        .apply("CAST(content AS CHAR) LIKE {0}", "%" + keyword + "%"))
                .orderByDesc("id")
                .last("limit " + limit);
        applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        return list(wrapper).stream().map(beanConverter::fromMessage).toList();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void clear(ClearReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "清空请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        Conversation conversation = conversationService.detail(req.getConversationId());
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            Zssert.isTrue(operator.getOperatorId().equals(conversation.getAccountA())
                            || operator.getOperatorId().equals(conversation.getAccountB()),
                    ResultCode.INVALID_PARAMS, "无权清空该会话");
        } else {
            Zssert.isTrue(groupService.isMember(conversation.getGroupId(), operator.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "当前账号不在群内");
        }
        Message last = getOne(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, req.getConversationId())
                .orderByDesc(Message::getId)
                .last("limit 1"));
        delete(DeleteReq.builder()
                .conversationId(req.getConversationId())
                .messageId(last == null ? 0L : last.getId())
                .deleteType(MessageDeletion.DeleteType.CHAT)
                .operator(operator)
                .build());
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void systemNotice(SystemNoticeReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "系统提示请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Conversation conversation = conversationService.detail(req.getConversationId());
        Zssert.isTrue(conversation.getType() == Conversation.Type.GROUP,
                ResultCode.INVALID_PARAMS, "系统提示仅用于群聊");
        SystemContent content = new SystemContent(req.getTip());
        content.check();
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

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
        save(message);
        MessageDTO inserted = beanConverter.fromMessage(getById(message.getId()));
        conversationService.touch(req.getConversationId(), message.getId(), now, operator);
        eventProducer.send(ImEventCode.IM_MESSAGE_INSERTED,
                ImMessageInsertedPayload.builder().newValue(inserted).build());
        push(conversation, operator.getTenantId(), CMD_SYSTEM, inserted);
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
                .map(Message::typedContent)
                .filter(RecallContent.class::isInstance)
                .map(RecallContent.class::cast)
                .map(RecallContent::getRecallOf)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /** 给自己发出的消息装配已读/未读人数：读取各参与方的会话已读水位，不落 per-message 回执列 */
    private void assembleReadStatus(List<MessageDTO> messages, Long conversationId, Long accountId) {
        if (messages == null || messages.isEmpty() || conversationId == null || accountId == null) {
            return;
        }
        Conversation conversation = conversationService.detail(conversationId);
        Map<Long, Long> watermarks = conversationReadMapper.selectList(
                        Wrappers.<ConversationRead>lambdaQuery()
                                .eq(ConversationRead::getConversationId, conversationId))
                .stream()
                .filter(item -> item.getAccountId() != null && item.getLastReadMessageId() != null)
                .collect(Collectors.toMap(ConversationRead::getAccountId,
                        ConversationRead::getLastReadMessageId, Math::max));

        List<Long> recipients;
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            recipients = List.of(conversation.getAccountA(), conversation.getAccountB()).stream()
                    .filter(id -> !accountId.equals(id))
                    .toList();
        } else {
            recipients = groupService.listMembers(conversation.getGroupId()).stream()
                    .filter(item -> item.getStatus() == GroupMember.Status.JOINED)
                    .map(ImGroupService.GroupMemberDTO::getAccountId)
                    .filter(id -> id != null && !accountId.equals(id))
                    .distinct()
                    .toList();
        }

        for (MessageDTO message : messages) {
            Long messageId = message.getId();
            if (messageId == null || !accountId.equals(message.getSenderId())) {
                continue;
            }
            int read = (int) recipients.stream()
                    .filter(id -> watermarks.getOrDefault(id, 0L) >= messageId)
                    .count();
            message.setReadCount(read);
            message.setUnreadCount(recipients.size() - read);
        }
    }

    private void push(Conversation conversation, Long tenantId, int cmd, MessageDTO message) {
        Set<Long> recipients;
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            recipients = Set.of(conversation.getAccountA(), conversation.getAccountB()).stream()
                    .filter(accountId -> !settingService.isBlocked(conversation.getId(), accountId))
                    .collect(Collectors.toSet());
        } else {
            recipients = groupService.listMembers(conversation.getGroupId()).stream()
                    .map(ImGroupService.GroupMemberDTO::getAccountId)
                    .collect(Collectors.toSet());
        }
        sessionRegistry.push(tenantId, recipients, cmd, message);
    }

    /**
     * 按 MsgType 把 content 反序列化为对应的内容类，再调用其 {@code check()} 校验；
     * SYSTEM / RECALL 不允许客户端直发，避免伪造系统消息。
     */
    private void validateContent(SendReq req) {
        Message.MsgType type = req.getMessageType();
        Zssert.isTrue(type.sendable(), ResultCode.INVALID_PARAMS, "该消息类型不支持直接发送");
        IMessageContent content;
        try {
            content = JsonUtil.convert(req.getContent(), type.getContentClass());
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("消息内容格式错误");
        }
        Zssert.notNull(content, ResultCode.INVALID_PARAMS, "消息内容不能为空");
        content.check();
    }

    private void checkConversation(Long conversationId, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Conversation conversation = conversationService.detail(conversationId);
        if (conversation.getType() == Conversation.Type.GROUP) {
            Zssert.isTrue(groupService.isMember(conversation.getGroupId(), operator.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "当前账号不在群内");
        }
    }
}
