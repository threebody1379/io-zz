package io.zz.sns.external.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.service.MessageService;
import io.zz.sns.external.service.MessageSyncSupport;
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

/**
 * 私信消息接口：本地消息只读查询 + 平台回复 / 主动拉取。
 * 消息 append-only，不提供手工新增 / 修改；操作人由 WebOperatorResolver 注入。
 */
@RestController
@RequestMapping("/message")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;
    private final MessageSyncSupport messageSyncSupport;

    @PostMapping("/page")
    public IPage<MessageService.MessageDTO> page(@RequestBody MessageService.PageReq req) {
        return messageService.page(req);
    }

    @PostMapping("/list")
    public List<MessageService.MessageDTO> list(@RequestBody MessageService.ListReq req) {
        return messageService.list(req);
    }

    @PostMapping("/detail")
    public MessageService.MessageDTO detail(@RequestBody DetailReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        Zssert.checkNonNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        return messageService.list(MessageService.ListReq.builder()
                        .id(req.getId())
                        .conversationId(req.getConversationId())
                        .limitSize(1)
                        .build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/reply")
    public MessageSyncSupport.ReplyDTO reply(@RequestBody ReplyReq req, WebOperator operator) {
        return messageSyncSupport.reply(req.toReq(operator));
    }

    @PostMapping("/sync")
    public MessageSyncSupport.SyncMessagesDTO sync(@RequestBody SyncReq req, WebOperator operator) {
        return messageSyncSupport.syncMessages(req.toReq(operator));
    }

    @Data
    static class DetailReq {
        Long id;
        Long conversationId;
    }

    @Data
    static class ReplyReq {
        Long conversationId;
        Long accountId;
        String platformFanId;
        String content;

        public MessageSyncSupport.ReplyReq toReq(WebOperator operator) {
            return MessageSyncSupport.ReplyReq.builder()
                    .conversationId(conversationId)
                    .accountId(accountId)
                    .platformFanId(platformFanId)
                    .content(content)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SyncReq {
        Long accountId;
        String cursor;
        Integer size;

        public MessageSyncSupport.SyncMessagesReq toReq(WebOperator operator) {
            return MessageSyncSupport.SyncMessagesReq.builder()
                    .accountId(accountId)
                    .cursor(cursor)
                    .size(size)
                    .operator(operator)
                    .build();
        }
    }
}
