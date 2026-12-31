package io.zz.sns.external.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.Message;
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
 * 私信消息明细：append-only，只有 page / list / detail 语义与内部 insert。
 * <p>
 * 消息表无 tenant_id，所有查询必须先经父会话确认归属；平台调用与会话水位维护不在此服务。
 */
public interface MessageService {

    IPage<MessageDTO> page(PageReq req);

    List<MessageDTO> list(ListReq req);

    /** 取会话内最近一条接收消息，用于推导已读水位；没有时返回 null */
    MessageDTO latestInbound(Long conversationId);

    /** 幂等写入：平台消息 ID 非空且已存在时直接返回原记录 */
    MessageDTO insert(InsertReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 必填：本表无 tenant_id，以父会话为隔离入口 */
        Long conversationId;

        Long accountId;

        Account.Platform platform;

        Message.MessageDirection direction;

        Message.MessageType messageType;

        String platformMessageId;
        String platformFanId;

        @CriteriaField(field = "sendTime", operator = Operator.GE)
        LocalDateTime sendTimeFrom;

        @CriteriaField(field = "sendTime", operator = Operator.LT)
        LocalDateTime sendTimeTo;

        @CriteriaField(ignore = true)
        Integer limitSize;

        public QueryWrapper<Message> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Message.class);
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
    class InsertReq {
        Message message;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MessageDTO extends Message {
    }
}
