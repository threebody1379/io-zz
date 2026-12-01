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

    @PostMapping("/recall")
    public ImMessageService.MessageDTO recall(@RequestBody RecallReq req, WebOperator operator) {
        return messageService.recall(req.toReq(operator));
    }

    @PostMapping("/delete")
    public void delete(@RequestBody DeleteReq req, WebOperator operator) {
        messageService.delete(req.toReq(operator));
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
        String clientMsgId;

        ImMessageService.SendReq toReq(WebOperator operator) {
            Zssert.notNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
            Zssert.notNull(messageType, ResultCode.INVALID_PARAMS, "消息类型不能为空");
            return ImMessageService.SendReq.builder()
                    .conversationId(conversationId)
                    .receiverId(receiverId)
                    .messageType(messageType)
                    .content(content)
                    .clientMsgId(clientMsgId)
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
}
