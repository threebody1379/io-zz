package io.zz.sns.external.service;

import io.zz.sns.external.adapter.PlatformAdapter;
import io.zz.sns.external.adapter.PlatformAdapterRegistry;
import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.ApiLog;
import io.zz.sns.external.entity.Conversation;
import io.zz.sns.external.entity.Message;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.toolkit.RateLimitRule;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.redis.limiter.RateLimiter;
import io.zz.support.redis.limiter.RateLimiterBuilder;
import jakarta.annotation.PostConstruct;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * 私信同步支撑：平台消息落库、回复、主动拉取与已读水位维护。
 * <p>
 * 微信没有主动拉取粉丝消息的开放接口，接收走公众号事件回调（{@link #applyIncoming}），
 * 不支持的平台在 {@link PlatformAdapter#pullMessages} 直接抛参数错误并留审计日志。
 * 消息表 append-only 且无 tenant_id，写入前必须经父账号 / 父会话确认归属。
 */
@Component
@RequiredArgsConstructor
public class MessageSyncSupport {

    private final AccountMapper accountMapper;
    private final PlatformAdapterRegistry adapterRegistry;
    private final ApiLogService apiLogService;
    private final ConversationService conversationService;
    private final MessageService messageService;
    private final RateLimiterBuilder rateLimiterBuilder;

    private RateLimiter replyRateLimiter;
    private RateLimiter syncRateLimiter;

    @PostConstruct
    public void initRateLimiter() {
        // 按账号限流：回复 30 次/分钟，拉取 60 次/分钟，避免触发平台风控
        replyRateLimiter = rateLimiterBuilder.build("sns-message-reply",
                RateLimitRule.builder().permit(30).interval(1).timeUnit(ChronoUnit.MINUTES).build());
        syncRateLimiter = rateLimiterBuilder.build("sns-message-sync",
                RateLimitRule.builder().permit(60).interval(1).timeUnit(ChronoUnit.MINUTES).build());
    }

    /**
     * 平台事件入口（微信 XML 消息回调）：按平台消息 ID 幂等落库，并推进会话快照与未读。
     */
    public void applyIncoming(IncomingMessageReq req) {
        Zssert.checkNonNull(req, "私信事件不能为空");
        Zssert.checkNonNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkStringNotEmpty(req.getPlatformFanId(), ResultCode.INVALID_PARAMS, "粉丝ID不能为空");
        Account account = loadAccount(req.getAccountId());
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        withTenant(account, () -> ingest(account, PlatformAdapter.PlatformMessageDTO.builder()
                .platformConversationId(req.getPlatformConversationId())
                .platformFanId(req.getPlatformFanId())
                .platformMessageId(req.getPlatformMessageId())
                .direction(Message.MessageDirection.IN)
                .messageType(req.getMessageType())
                .content(req.getContent())
                .sendTime(req.getSendTime())
                .ext(req.getExt())
                .build(), operator));
    }

    /**
     * 回复私信：平台调用成功后才落 OUT 消息，失败只留调用日志，不污染会话快照。
     */
    public ReplyDTO reply(ReplyReq req) {
        Zssert.checkNonNull(req, "回复请求不能为空");
        Zssert.checkStringNotEmpty(req.getContent(), ResultCode.INVALID_PARAMS, "回复内容不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

        ConversationService.ConversationDTO conversation = req.getConversationId() == null
                ? null : conversationService.detail(req.getConversationId());
        Long accountId = req.getAccountId() == null
                ? (conversation == null ? null : conversation.getAccountId()) : req.getAccountId();
        String platformFanId = StringUtils.defaultIfBlank(req.getPlatformFanId(),
                conversation == null ? null : conversation.getPlatformFanId());
        Zssert.checkNonNull(accountId, ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkStringNotEmpty(platformFanId, ResultCode.INVALID_PARAMS, "接收方粉丝ID不能为空");

        Account account = loadAccount(accountId);
        Zssert.check(account.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "账号已停用");
        Zssert.isTrue(replyRateLimiter == null || replyRateLimiter.tryAcquire(account.getId()),
                ResultCode.OPERATE_TOO_FREQUENTLY, "账号私信回复调用过于频繁");

        PlatformAdapter adapter = adapterRegistry.getAdapter(account.getPlatform());
        long start = System.currentTimeMillis();
        ApiLog.Status status = ApiLog.Status.SUCCESS;
        String error = null;
        try {
            PlatformAdapter.ReplyResultDTO result = adapter.replyMessage(account,
                    PlatformAdapter.ReplyMessageCommand.builder()
                            .platformFanId(platformFanId)
                            .content(req.getContent())
                            .messageType(Message.MessageType.TEXT)
                            .build());
            MessageService.MessageDTO saved = withTenant(account, () -> ingest(account,
                    PlatformAdapter.PlatformMessageDTO.builder()
                            .platformConversationId(conversation == null
                                    ? platformFanId : conversation.getPlatformConversationId())
                            .platformFanId(platformFanId)
                            .platformMessageId(result == null ? null : result.getPlatformMessageId())
                            .direction(Message.MessageDirection.OUT)
                            .messageType(Message.MessageType.TEXT)
                            .content(req.getContent())
                            .sendTime(LocalDateTime.now())
                            .build(), operator));
            Zssert.checkNonNull(saved, ResultCode.RUNTIME_EXCEPTION, "回复消息落库失败");
            return ReplyDTO.builder()
                    .conversationId(saved.getConversationId())
                    .messageId(saved.getId())
                    .platformMessageId(result == null ? null : result.getPlatformMessageId())
                    .build();
        } catch (BusinessException e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw e;
        } catch (Exception e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw ResultCode.NETWORK_FAILURE.toException("私信回复失败", e);
        } finally {
            apiLogService.record(ApiLogService.RecordReq.builder()
                    .platform(account.getPlatform())
                    .accountId(account.getId())
                    .api(ApiLogService.API_REPLY_MESSAGE)
                    .requestSummary(String.format("fan=%s,length=%s", platformFanId,
                            StringUtils.length(req.getContent())))
                    .status(status)
                    .costMs((int) (System.currentTimeMillis() - start))
                    .error(error)
                    .operator(operator)
                    .build());
        }
    }

    /**
     * 主动拉取平台私信（未来平台接入）：不支持的平台由适配器抛参数错误并记录失败日志。
     */
    public SyncMessagesDTO syncMessages(SyncMessagesReq req) {
        Zssert.checkNonNull(req, "同步请求不能为空");
        Zssert.checkNonNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        Account account = loadAccount(req.getAccountId());
        Zssert.check(account.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "账号已停用");
        Zssert.isTrue(syncRateLimiter == null || syncRateLimiter.tryAcquire(account.getId()),
                ResultCode.OPERATE_TOO_FREQUENTLY, "账号私信同步调用过于频繁");

        PlatformAdapter adapter = adapterRegistry.getAdapter(account.getPlatform());
        long start = System.currentTimeMillis();
        ApiLog.Status status = ApiLog.Status.SUCCESS;
        String error = null;
        try {
            PlatformAdapter.MessagePageDTO page = adapter.pullMessages(account,
                    PlatformAdapter.MessageQuery.builder().cursor(req.getCursor()).size(req.getSize()).build());
            List<PlatformAdapter.PlatformMessageDTO> messages = page == null || CollectionUtils.isEmpty(page.getMessages())
                    ? List.of() : page.getMessages();
            AtomicInteger inserted = new AtomicInteger();
            withTenant(account, () -> {
                messages.forEach(message -> {
                    if (ingest(account, message, operator) != null) {
                        inserted.incrementAndGet();
                    }
                });
                return null;
            });
            return SyncMessagesDTO.builder()
                    .accountId(account.getId())
                    .platform(account.getPlatform())
                    .fetched(messages.size())
                    .inserted(inserted.get())
                    .nextCursor(page == null ? null : page.getNextCursor())
                    .hasMore(page != null && Boolean.TRUE.equals(page.getHasMore()))
                    .build();
        } catch (BusinessException e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw e;
        } catch (Exception e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw ResultCode.NETWORK_FAILURE.toException("私信同步失败", e);
        } finally {
            apiLogService.record(ApiLogService.RecordReq.builder()
                    .platform(account.getPlatform())
                    .accountId(account.getId())
                    .api(ApiLogService.API_PULL_MESSAGES)
                    .requestSummary(String.format("cursor=%s,size=%s", req.getCursor(), req.getSize()))
                    .status(status)
                    .costMs((int) (System.currentTimeMillis() - start))
                    .error(error)
                    .operator(operator)
                    .build());
        }
    }

    /** 标记已读：未指定水位时取会话内最近一条接收消息 */
    public ConversationService.ConversationDTO markRead(MarkReadReq req) {
        Zssert.checkNonNull(req, "已读请求不能为空");
        ConversationService.ConversationDTO conversation = conversationService.detail(req.getId());
        String lastReadMessageId = StringUtils.defaultIfBlank(req.getLastReadMessageId(), null);
        if (lastReadMessageId == null) {
            MessageService.MessageDTO latest = messageService.latestInbound(conversation.getId());
            lastReadMessageId = latest == null ? null : latest.getPlatformMessageId();
        }
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        return conversationService.markRead(ConversationService.MarkReadReq.builder()
                .id(conversation.getId())
                .lastReadMessageId(lastReadMessageId)
                .operator(operator)
                .build());
    }

    /**
     * 单条消息 + 会话快照落库：先查重，再写会话，最后 append-only 写消息。
     * 返回 null 表示平台重推的重复消息，不重复累计未读。
     */
    private MessageService.MessageDTO ingest(Account account, PlatformAdapter.PlatformMessageDTO data,
                                             WebOperator operator) {
        Zssert.checkNonNull(data, "消息不能为空");
        String conversationId = StringUtils.defaultIfBlank(data.getPlatformConversationId(), data.getPlatformFanId());
        Zssert.checkStringNotEmpty(conversationId, ResultCode.INVALID_PARAMS, "平台会话ID不能为空");
        Zssert.checkStringNotEmpty(data.getPlatformFanId(), ResultCode.INVALID_PARAMS, "粉丝ID不能为空");

        ConversationService.ConversationDTO exist = conversationService.list(
                ConversationService.ListReq.builder()
                        .accountId(account.getId())
                        .platform(account.getPlatform())
                        .platformConversationId(conversationId)
                        .limitSize(1)
                        .build()).stream().findFirst().orElse(null);
        if (exist != null && StringUtils.isNotBlank(data.getPlatformMessageId())) {
            MessageService.MessageDTO duplicate = messageService.list(MessageService.ListReq.builder()
                    .conversationId(exist.getId())
                    .platformMessageId(data.getPlatformMessageId())
                    .limitSize(1)
                    .build()).stream().findFirst().orElse(null);
            if (duplicate != null) {
                return null;
            }
        }

        Message.MessageDirection direction = data.getDirection() == null
                ? Message.MessageDirection.IN : data.getDirection();
        int unread = exist == null ? 0 : (exist.getUnreadCount() == null ? 0 : exist.getUnreadCount());
        if (direction == Message.MessageDirection.IN) {
            unread++;
        }
        Conversation conversation = Conversation.builder()
                .id(exist == null ? null : exist.getId())
                .platform(account.getPlatform())
                .accountId(account.getId())
                .platformConversationId(conversationId)
                .platformFanId(data.getPlatformFanId())
                .lastMessage(summarize(data))
                .lastMessageTime(data.getSendTime() == null ? LocalDateTime.now() : data.getSendTime())
                .lastReadMessageId(exist == null ? null : exist.getLastReadMessageId())
                .unreadCount(unread)
                .status(exist == null ? Conversation.ConversationStatus.OPEN : exist.getStatus())
                .build();
        ConversationService.ConversationDTO savedConversation = conversationService.upsert(
                ConversationService.UpsertReq.builder().conversation(conversation).operator(operator).build());

        return messageService.insert(MessageService.InsertReq.builder()
                .message(Message.builder()
                        .platform(account.getPlatform())
                        .accountId(account.getId())
                        .conversationId(savedConversation.getId())
                        .platformMessageId(StringUtils.defaultIfBlank(data.getPlatformMessageId(), null))
                        .direction(direction)
                        .messageType(data.getMessageType() == null ? Message.MessageType.TEXT : data.getMessageType())
                        .platformFanId(data.getPlatformFanId())
                        .content(StringUtils.abbreviate(data.getContent(), 5000))
                        .sendTime(data.getSendTime() == null ? LocalDateTime.now() : data.getSendTime())
                        .ext(data.getExt())
                        .build())
                .operator(operator)
                .build());
    }

    private static String summarize(PlatformAdapter.PlatformMessageDTO data) {
        Message.MessageType type = data.getMessageType() == null ? Message.MessageType.TEXT : data.getMessageType();
        String prefix = type == Message.MessageType.TEXT ? "" : "[" + type.getDesc() + "] ";
        return StringUtils.abbreviate(prefix + StringUtils.defaultString(data.getContent()), 512);
    }

    private Account loadAccount(Long accountId) {
        // 回调无登录上下文：先跨租户定位账号，随后在 withTenant 内建立隔离上下文再读写业务表
        Account account = CrossTenantQuery.call(() -> accountMapper.selectById(accountId));
        Zssert.checkNonNull(account, ResultCode.ENTITY_NOT_FOUND, "账号不存在");
        // 有登录上下文时必须同租户，避免跨租户用账号 ID 操作他人私信
        var currentTenant = DataIsolationContext.getTenant();
        if (currentTenant != null) {
            Zssert.check(currentTenant.getTenantId().equals(account.getTenantId()),
                    ResultCode.ENTITY_NOT_FOUND, "账号不存在");
        }
        return account;
    }

    private <T> T withTenant(Account account, Supplier<T> action) {
        boolean needInit = DataIsolationContext.getTenant() == null;
        if (needInit) {
            DataIsolationContext.init(account.getTenantId());
        }
        try {
            return action.get();
        } finally {
            if (needInit) {
                DataIsolationContext.clear();
            }
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class IncomingMessageReq {
        Long accountId;
        /** 微信没有独立会话 ID，传对端 openid */
        String platformConversationId;
        String platformFanId;
        String platformMessageId;
        Message.MessageType messageType;
        String content;
        LocalDateTime sendTime;
        /** 平台原始字段，只放非检索内容 */
        Map<String, Object> ext;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReplyReq {
        /** 指定会话时账号 / 粉丝 ID 可省略 */
        Long conversationId;
        Long accountId;
        String platformFanId;
        String content;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReplyDTO {
        Long conversationId;
        Long messageId;
        String platformMessageId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SyncMessagesReq {
        Long accountId;
        String cursor;
        Integer size;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SyncMessagesDTO {
        Long accountId;
        Account.Platform platform;
        Integer fetched;
        Integer inserted;
        String nextCursor;
        Boolean hasMore;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MarkReadReq {
        Long id;
        /** 不传则取会话内最近一条接收消息 */
        String lastReadMessageId;
        WebOperator operator;
    }
}
