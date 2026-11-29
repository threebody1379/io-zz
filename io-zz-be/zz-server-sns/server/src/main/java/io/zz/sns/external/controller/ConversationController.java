package io.zz.sns.external.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.service.ConversationService;
import io.zz.sns.external.service.MessageSyncSupport;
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
 * 私信会话接口：只读查询 + 标记已读，会话快照由平台消息事件 / 回复流程维护。
 * 写操作的操作人由 WebOperatorResolver 注入，不放进请求体。
 */
@RestController
@RequestMapping("/conversation")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;
    private final MessageSyncSupport messageSyncSupport;

    @PostMapping("/page")
    public IPage<ConversationService.ConversationDTO> page(@RequestBody ConversationService.PageReq req) {
        return conversationService.page(req);
    }

    @PostMapping("/list")
    public List<ConversationService.ConversationDTO> list(@RequestBody ConversationService.ListReq req) {
        return conversationService.list(req);
    }

    @PostMapping("/detail")
    public ConversationService.ConversationDTO detail(@RequestBody DetailReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return conversationService.detail(req.getId());
    }

    @PostMapping("/read")
    public ConversationService.ConversationDTO read(@RequestBody ReadReq req, WebOperator operator) {
        return messageSyncSupport.markRead(req.toReq(operator));
    }

    @Data
    static class DetailReq {
        Long id;
    }

    @Data
    static class ReadReq {
        Long id;
        /** 已读到的平台消息 ID，不传取最近一条接收消息 */
        String lastReadMessageId;

        public MessageSyncSupport.MarkReadReq toReq(WebOperator operator) {
            return MessageSyncSupport.MarkReadReq.builder()
                    .id(id)
                    .lastReadMessageId(lastReadMessageId)
                    .operator(operator)
                    .build();
        }
    }
}
