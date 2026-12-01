package io.zz.sns.im.controller;

import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImConversationSettingService;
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
import java.util.Set;

@RestController
@RequestMapping("/im/conversation")
@RequiredArgsConstructor
public class ImConversationController {

    private final ImConversationService conversationService;
    private final ImConversationSettingService settingService;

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

    /** 聊天中查看对方账号资料（同租户，含在线状态） */
    @PostMapping("/profile")
    public ImConversationService.AccountProfileDTO profile(@RequestBody ProfileReq req,
                                                           WebOperator operator) {
        Zssert.notNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号不能为空");
        return conversationService.profile(req.getAccountId(), operator);
    }

    /** 当前租户在线账号 ID 集合，用于会话列表在线标记 */
    @PostMapping("/online-ids")
    public Set<Long> onlineIds(WebOperator operator) {
        return conversationService.onlineAccountIds(operator == null ? null : operator.getTenantId());
    }

    /** 会话设置（免打扰 / 置顶 / 黑名单 / 备注），按当前账号隔离；群聊仅支持免打扰 / 置顶 */
    @PostMapping("/settings")
    public ImConversationSettingService.SettingDTO settings(@RequestBody SettingReq req,
                                                            WebOperator operator) {
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        return settingService.get(req.getConversationId(), operator.getOperatorId());
    }

    @PostMapping("/settings/upsert")
    public ImConversationSettingService.SettingDTO upsertSettings(@RequestBody UpsertSettingReq req,
                                                                 WebOperator operator) {
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        return settingService.upsert(req.toReq(operator), operator);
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
    static class ProfileReq {
        Long accountId;
    }

    @Data
    static class AccountOptionsReq {
        String keyword;
    }

    @Data
    static class SettingReq {
        Long conversationId;
    }

    @Data
    static class UpsertSettingReq {
        Long conversationId;
        Boolean muted;
        Boolean pinned;
        Boolean blocked;
        String remark;

        ImConversationSettingService.UpsertReq toReq(WebOperator operator) {
            return ImConversationSettingService.UpsertReq.builder()
                    .conversationId(conversationId)
                    .muted(muted)
                    .pinned(pinned)
                    .blocked(blocked)
                    .remark(remark)
                    .operator(operator)
                    .build();
        }
    }
}
