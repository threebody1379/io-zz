package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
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
import io.zz.sns.im.entity.content.TextContent;
import io.zz.sns.im.entity.content.VideoContent;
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
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 消息处理器共用的只读校验、过滤与装配能力，不含具体操作的业务编排 */
@Component
@RequiredArgsConstructor
public class ImMessageSupport {

    public static final int CMD_PRIVATE = 3;
    public static final int CMD_GROUP = 4;
    public static final int CMD_SYSTEM = 5;
    public static final int CMD_RECALL = 10;

    private final ImMessageMapper messageMapper;
    private final ImConversationService conversationService;
    private final ImConversationSettingService settingService;
    private final ImGroupService groupService;
    private final ImMessageDeletionMapper deletionMapper;
    private final ImConversationReadMapper conversationReadMapper;
    private final AccountApi accountApi;
    private final BeanConverter beanConverter;
    private final ImSessionRegistry sessionRegistry;
    private final ImProperties properties;

    public WebOperator operator(WebOperator operator) {
        return operator == null ? WebOperator.SYS : operator;
    }

    public void checkConversation(Long conversationId, WebOperator operator) {
        Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Conversation conversation = conversationService.detail(conversationId);
        if (conversation.getType() == Conversation.Type.GROUP) {
            Zssert.isTrue(groupService.isMember(conversation.getGroupId(), operator.getOperatorId()),
                    ResultCode.INVALID_PARAMS, "当前账号不在群内");
        }
    }

    /**
     * 对所有消息读取入口统一施加可见性过滤：
     * CHAT 删除是水位（id > max），MESSAGE 删除是单条 ID 黑名单，撤回是另一套 ID 黑名单。
     * 删除只影响当前账号的视图，撤回则按 RECALL 消息对会话全局生效。
     */
    public void applyFilters(QueryWrapper<Message> wrapper, Long conversationId, Long accountId) {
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

    /**
     * 会话内被撤回的原消息 ID；撤回不改原消息，而是追加 RECALL 消息并在 content.recallOf 中记录目标。
     * 为防止全表扫描，最多回溯最近 10000 条撤回消息。
     */
    public Set<Long> recalledIds(Long conversationId) {
        return messageMapper.selectList(Wrappers.<Message>lambdaQuery()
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
    }

    /** 校验当前账号可见的消息（会话归属 + 删除水位 + 撤回过滤） */
    public ImMessageService.MessageDTO requireAccessible(Long messageId, WebOperator operator) {
        Zssert.notNull(messageId, ResultCode.INVALID_PARAMS, "消息ID不能为空");
        WebOperator current = operator(operator);
        Message original = messageMapper.selectById(messageId);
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
        QueryWrapper<Message> wrapper = Wrappers.<Message>query()
                .eq("id", messageId)
                .eq("conversation_id", original.getConversationId());
        applyFilters(wrapper, original.getConversationId(), current.getOperatorId());
        List<ImMessageService.MessageDTO> visible = messageMapper.selectList(wrapper).stream()
                .map(beanConverter::fromMessage).toList();
        Zssert.checkNotEmpty(visible, ResultCode.ENTITY_NOT_FOUND, "消息不存在或已被删除/撤回");
        return visible.getFirst();
    }

    /** 引用只允许同会话消息，快照由服务端生成，避免客户端伪造引用内容 */
    public Map<String, Object> buildQuote(Long quotedId, Long conversationId, WebOperator operator) {
        ImMessageService.MessageDTO quoted = requireAccessible(quotedId, operator);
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
    public String summaryOf(Message message) {
        IMessageContent content = message.typedContent();
        if (content instanceof TextContent text) {
            return StringUtils.abbreviate(text.getText(), 200);
        }
        if (content instanceof FileContent file) {
            String name = StringUtils.defaultIfBlank(file.getFileName(), file.getFileKey());
            String prefix = switch (message.getMessageType()) {
                case IMAGE -> "[图片]";
                case AUDIO -> "[语音]";
                case VIDEO -> "[视频]";
                default -> "[文件]";
            };
            return prefix + " " + StringUtils.abbreviate(name, 180);
        }
        if (content instanceof LinkContent link) {
            return "[链接] " + StringUtils.abbreviate(
                    StringUtils.defaultIfBlank(link.getTitle(), link.getUrl()), 190);
        }
        if (content instanceof LocationContent location) {
            return "[位置] " + StringUtils.abbreviate(location.getAddress(), 190);
        }
        if (content instanceof AudioContent || content instanceof VideoContent) {
            return "[" + message.getMessageType().getDesc() + "]";
        }
        return "[" + (message.getMessageType() == null ? "消息" : message.getMessageType().getDesc()) + "]";
    }

    /**
     * 按 MsgType 把 content 反序列化为对应的内容类，再调用其 check() 校验；
     * SYSTEM / RECALL 不允许客户端直发，避免伪造系统消息。
     */
    public void validateContent(ImMessageService.SendReq req) {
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

    /** 给自己发出的消息装配已读/未读人数，不落 per-message 回执列 */
    public void assembleReadStatus(List<ImMessageService.MessageDTO> messages, Long conversationId, Long accountId) {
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

        for (ImMessageService.MessageDTO message : messages) {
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

    /**
     * 单聊按当前账号的会话设置过滤黑名单，群聊按在群成员推送（不走单聊黑名单）；
     * 实际发送由单实例内存注册表完成。
     */
    public void push(Conversation conversation, Long tenantId, int cmd, ImMessageService.MessageDTO message) {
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

    public int syncLimit() {
        return properties.getSyncCount();
    }

    public int syncDays() {
        return properties.getSyncDays();
    }

    public List<AccountApi.AccountVO> accounts(Set<Long> ids) {
        return accountApi.list(AccountApi.ListByIdsReq.builder().ids(ids).build());
    }
}
