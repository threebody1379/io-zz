package io.zz.sns.external.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.Conversation;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 私信会话标准查询与水位维护：page / list / detail / upsert / markRead。
 * <p>
 * 会话带 tenant_id，按账号 / 平台收口；平台消息落库与回复由 {@code MessageSyncSupport} 编排，
 * 本服务只负责会话快照与未读水位，避免第三方调用与本地事务耦合。
 */
public interface ConversationService {

    IPage<ConversationDTO> page(PageReq req);

    List<ConversationDTO> list(ListReq req);

    /** 按 id 查单条，查不到抛 ENTITY_NOT_FOUND（租户隔离由 Mapper 保证） */
    ConversationDTO detail(Long id);

    /** 内部写入：按 id 更新，或按 (accountId, platform, platformConversationId) 幂等新增 */
    ConversationDTO upsert(UpsertReq req);

    /** 标记已读：推进 lastReadMessageId 并清零未读 */
    ConversationDTO markRead(MarkReadReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 按账号收口 */
        Long accountId;

        Account.Platform platform;

        String platformConversationId;
        String platformFanId;

        Conversation.ConversationStatus status;

        @CriteriaField(field = "lastMessageTime", operator = Operator.GE)
        LocalDateTime lastMessageTimeFrom;

        /** 只看未读会话（unread_count > 0） */
        @CriteriaField(ignore = true)
        Boolean unreadOnly;

        @CriteriaField(ignore = true)
        Integer limitSize;

        public QueryWrapper<Conversation> toQueryWrapper() {
            QueryWrapper<Conversation> wrapper = QueryWrapperHelper.fromBean(this, Conversation.class);
            if (Boolean.TRUE.equals(unreadOnly)) {
                wrapper.gt("unread_count", 0);
            }
            return wrapper;
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Conversation conversation;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MarkReadReq {
        Long id;
        /** 已读到的平台消息 ID，为空表示仅清零未读 */
        String lastReadMessageId;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ConversationDTO extends Conversation {
    }
}
