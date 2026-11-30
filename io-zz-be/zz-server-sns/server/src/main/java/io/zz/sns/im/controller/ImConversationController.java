package io.zz.sns.im.controller;

import io.zz.sns.im.service.ImConversationService;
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

@RestController
@RequestMapping("/im/conversation")
@RequiredArgsConstructor
public class ImConversationController {

    private final ImConversationService conversationService;

    @PostMapping("/list")
    public List<ImConversationService.ConversationDTO> list(@RequestBody ImConversationService.ListReq req) {
        return conversationService.list(req);
    }

    @PostMapping("/detail")
    public ImConversationService.ConversationDTO detail(@RequestBody DetailReq req) {
        Zssert.notNull(req.getId(), ResultCode.ENTITY_NOT_FOUND, "会话不存在");
        return conversationService.detail(req.getId());
    }

    @PostMapping("/read")
    public void read(@RequestBody ReadReq req, WebOperator operator) {
        conversationService.markRead(req.getConversationId(), req.getMessageId(), operator);
    }

    @Data
    static class DetailReq {
        Long id;
    }

    @Data
    static class ReadReq {
        Long conversationId;
        Long messageId;
    }
}
