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
    public List<ImConversationService.ConversationDTO> list(@RequestBody ImConversationService.ListReq req,
                                                            WebOperator operator) {
        req.setOperator(operator);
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

    /** 撤销已读 / 标记未读：回退到上次推进前的已读水位，单聊与群聊同语义 */
    @PostMapping("/unread")
    public void unread(@RequestBody UnreadReq req, WebOperator operator) {
        conversationService.markUnread(req.getConversationId(), operator);
    }

    /** 发起单聊的可选账号（当前租户，最多 200 个；支持按账号名/姓名本地过滤） */
    @PostMapping("/account-options")
    public List<ImConversationService.AccountOptionDTO> accountOptions(
            @RequestBody AccountOptionsReq req) {
        return conversationService.listAccountOptions(req.getKeyword());
    }

    /** 发起单聊：传对方 IAM accountId，服务端归一化会话并校验同租户 */
    @PostMapping("/private")
    public ImConversationService.ConversationDTO startPrivate(@RequestBody PrivateReq req,
                                                              WebOperator operator) {
        Zssert.notNull(req.getPeerAccountId(), ResultCode.INVALID_PARAMS, "对端账号不能为空");
        return conversationService.ensurePrivate(req.getPeerAccountId(), operator);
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

    @Data
    static class UnreadReq {
        Long conversationId;
    }

    @Data
    static class PrivateReq {
        Long peerAccountId;
    }

    @Data
    static class AccountOptionsReq {
        String keyword;
    }
}
