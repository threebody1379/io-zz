package io.zz.sns.im.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.MessageDeletion;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/im/message")
@RequiredArgsConstructor
public class ImMessageController {

    private final ImMessageService messageService;

    @PostMapping("/page")
    public IPage<ImMessageService.MessageDTO> page(@RequestBody ImMessageService.PageReq req,
                                                    WebOperator operator) {
        req.setOperator(operator);
        return messageService.page(req);
    }

    @PostMapping("/list")
    public List<ImMessageService.MessageDTO> list(@RequestBody ImMessageService.ListReq req,
                                                   WebOperator operator) {
        req.setOperator(operator);
        return messageService.list(req);
    }

    @PostMapping("/sync")
    public List<ImMessageService.MessageDTO> sync(@RequestBody SyncReq req, WebOperator operator) {
        return messageService.sync(req.toReq(operator));
    }

    @PostMapping("/upsert")
    public ImMessageService.MessageDTO upsert(@RequestBody UpsertReq req, WebOperator operator) {
        return messageService.send(req.toReq(operator));
    }

    /** 转发：messageIds 支持单条与多条，服务端逐条重发到目标会话 */
    @PostMapping("/forward")
    public List<ImMessageService.MessageDTO> forward(@RequestBody ForwardReq req, WebOperator operator) {
        return messageService.forward(req.toReq(operator));
    }

    @PostMapping("/recall")
    public ImMessageService.MessageDTO recall(@RequestBody RecallReq req, WebOperator operator) {
        return messageService.recall(req.toReq(operator));
    }

    @PostMapping("/delete")
    public void delete(@RequestBody DeleteReq req, WebOperator operator) {
        messageService.delete(req.toReq(operator));
    }

    /** 查找聊天消息：仅返回当前账号未被删除/未被撤回的消息 */
    @PostMapping("/search")
    public List<ImMessageService.MessageDTO> search(@RequestBody SearchReq req, WebOperator operator) {
        return messageService.search(req.toReq(operator));
    }

    /** 清空聊天记录：写入当前账号的会话删除水位，不影响对方 */
    @PostMapping("/clear")
    public void clear(@RequestBody ClearReq req, WebOperator operator) {
        messageService.clear(req.toReq(operator));
    }

    @Data
    static class SyncReq {
        Long conversationId;
        Long cursor;

        ImMessageService.SyncReq toReq(WebOperator operator) {
            return ImMessageService.SyncReq.builder()
                    .conversationId(conversationId)
                    .cursor(cursor)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class UpsertReq {
        Long conversationId;
        Long receiverId;
        Message.MsgType messageType;
        /** 按消息类型传对应的内容对象，例如 TEXT: {text: "你好"}、IMAGE: {fileKey, url, ...} */
        Map<String, Object> content;
        /** 被引用消息 ID，服务端生成引用快照 */
        Long quoteMessageId;
        String clientMsgId;

        ImMessageService.SendReq toReq(WebOperator operator) {
            Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
            Zssert.notNull(messageType, ResultCode.INVALID_PARAMS, "消息类型不能为空");
            return ImMessageService.SendReq.builder()
                    .conversationId(conversationId)
                    .receiverId(receiverId)
                    .messageType(messageType)
                    .content(content)
                    .quoteMessageId(quoteMessageId)
                    .clientMsgId(clientMsgId)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ForwardReq {
        Long targetConversationId;
        Long receiverId;
        List<Long> messageIds;

        ImMessageService.ForwardReq toReq(WebOperator operator) {
            Zssert.notNull(targetConversationId, ResultCode.INVALID_PARAMS, "目标会话ID不能为空");
            Zssert.checkNotEmpty(messageIds, ResultCode.INVALID_PARAMS, "请选择要转发的消息");
            return ImMessageService.ForwardReq.builder()
                    .targetConversationId(targetConversationId)
                    .receiverId(receiverId)
                    .messageIds(messageIds)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class RecallReq {
        Long messageId;

        ImMessageService.RecallReq toReq(WebOperator operator) {
            return ImMessageService.RecallReq.builder().messageId(messageId).operator(operator).build();
        }
    }

    @Data
    static class DeleteReq {
        Long conversationId;
        Long messageId;
        MessageDeletion.DeleteType deleteType;

        ImMessageService.DeleteReq toReq(WebOperator operator) {
            return ImMessageService.DeleteReq.builder()
                    .conversationId(conversationId)
                    .messageId(messageId)
                    .deleteType(deleteType)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SearchReq {
        Long conversationId;
        String keyword;
        Integer limitSize;

        ImMessageService.SearchReq toReq(WebOperator operator) {
            Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
            return ImMessageService.SearchReq.builder()
                    .conversationId(conversationId)
                    .keyword(keyword)
                    .limitSize(limitSize)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ClearReq {
        Long conversationId;

        ImMessageService.ClearReq toReq(WebOperator operator) {
            Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
            return ImMessageService.ClearReq.builder()
                    .conversationId(conversationId)
                    .operator(operator)
                    .build();
        }
    }
}
