package io.zz.sns.im.service;

import com.baomidou.mybatisplus.annotation.TableField;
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
 * 内部 IM 消息：append-only；发送 / 转发 / 引用 / 撤回 / 删除水位均经此服务落库。
 */
public interface ImMessageService {

    IPage<MessageDTO> page(PageReq req);

    /** 审计分页：按会话查询原始消息，不套用当前账号的删除水位、撤回过滤与群成员校验 */
    IPage<MessageDTO> auditPage(PageReq req);

    List<MessageDTO> list(ListReq req);

    /** 上线后按游标增量拉取，已应用删除水位与撤回过滤 */
    List<MessageDTO> sync(SyncReq req);

    MessageDTO send(SendReq req);

    /** 把一条或多条可见消息转发到目标会话，逐条重发并保留原内容 */
    List<MessageDTO> forward(ForwardReq req);

    /** 校验当前账号可见的消息（会话归属 + 删除水位 + 撤回过滤），不可见直接抛异常 */
    MessageDTO requireAccessible(Long messageId, WebOperator operator);

    MessageDTO recall(RecallReq req);

    void delete(DeleteReq req);

    /** 按关键字搜索当前账号可见的会话消息（已套用删除水位与撤回过滤） */
    List<MessageDTO> search(SearchReq req);

    /** 清空当前账号在会话中的消息（写入 CHAT 水位，不物理删除；单聊 / 群聊同语义） */
    void clear(ClearReq req);

    /** 服务端生成 SYSTEM 提示消息（群成员变更等事件消费侧调用） */
    void systemNotice(SystemNoticeReq req);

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
        /** 结构由 MsgType#getContentClass() 决定 */
        Map<String, Object> content;
        /** 被引用消息 ID；服务端生成 quote 快照，只支持同会话消息 */
        Long quoteMessageId;
        String clientMsgId;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ForwardReq {
        Long targetConversationId;
        Long receiverId;
        List<Long> messageIds;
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
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SearchReq {
        Long conversationId;
        String keyword;
        Integer limitSize;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ClearReq {
        Long conversationId;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SystemNoticeReq {
        Long conversationId;
        String tip;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MessageDTO extends Message {

        /** 自己发出的消息：已读人数（单聊为 0/1） */
        @TableField(exist = false)
        private Integer readCount;

        /** 自己发出的消息：未读人数；群聊按在群成员减去已读人数计算 */
        @TableField(exist = false)
        private Integer unreadCount;
    }
}
