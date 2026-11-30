package io.zz.sns.im.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.MessageDeletion;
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

import java.util.List;
import java.util.Map;

/**
 * 内部 IM 消息：append-only；发送 / 撤回 / 删除水位均经此服务落库。
 */
public interface ImMessageService {

    IPage<MessageDTO> page(PageReq req);

    List<MessageDTO> list(ListReq req);

    /** 上线后按游标增量拉取，已应用删除水位与撤回过滤 */
    List<MessageDTO> sync(SyncReq req);

    MessageDTO send(SendReq req);

    MessageDTO recall(RecallReq req);

    void delete(DeleteReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        Long conversationId;
        Long senderId;
        Message.MsgType messageType;
        String clientMsgId;
        @CriteriaField(field = "id", operator = Operator.GE)
        Long idFrom;

        @CriteriaField(ignore = true)
        Integer limitSize;

        /** 仅用于套用当前账号的删除水位，不写请求体 */
        @CriteriaField(ignore = true)
        WebOperator operator;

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
    class SyncReq {
        Long conversationId;
        Long cursor;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        Long conversationId;
        Long receiverId;
        Message.MsgType messageType;
        String content;
        Map<String, Object> ext;
        String clientMsgId;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RecallReq {
        Long messageId;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DeleteReq {
        Long conversationId;
        Long messageId;
        MessageDeletion.DeleteType deleteType;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MessageDTO extends Message {
    }
}
