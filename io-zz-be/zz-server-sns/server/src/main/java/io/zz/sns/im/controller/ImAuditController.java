package io.zz.sns.im.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImMessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 聊天审计：管理端查询，不注入 WebOperator，仅保留租户行级隔离 */
@RestController
@RequestMapping("/im/audit")
@RequiredArgsConstructor
public class ImAuditController {

    private final ImConversationService conversationService;
    private final ImMessageService messageService;

    @PostMapping("/conversation/list")
    public List<ImConversationService.ConversationDTO> conversations(
            @RequestBody ImConversationService.ListReq req) {
        return conversationService.auditList(req);
    }

    @PostMapping("/message/page")
    public IPage<ImMessageService.MessageDTO> messages(@RequestBody ImMessageService.PageReq req) {
        return messageService.auditPage(req);
    }
}
