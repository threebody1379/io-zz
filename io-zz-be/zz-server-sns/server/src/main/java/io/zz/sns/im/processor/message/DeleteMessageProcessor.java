package io.zz.sns.im.processor.message;

import io.zz.sns.im.dao.ImMessageDeletionMapper;
import io.zz.sns.im.entity.MessageDeletion;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImMessageDeletedPayload;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DeleteMessageProcessor implements ImMessageProcessor {

    private final ImMessageDeletionMapper deletionMapper;
    private final ImConversationService conversationService;
    private final ImMessageSupport support;
    private final EventProducer eventProducer;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.DELETE;
    }

    @Override
    public Object process(Object... args) {
        delete((ImMessageService.DeleteReq) args[0]);
        return null;
    }

    /**
     * 删除只写当前账号的删除记录，不物理删除消息；MESSAGE 为单条 ID 黑名单，CHAT 为会话水位。
     */
    public void delete(ImMessageService.DeleteReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "删除请求不能为空");
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.notNull(req.getDeleteType(), ResultCode.INVALID_PARAMS, "删除类型不能为空");
        WebOperator operator = support.operator(req.getOperator());
        conversationService.detail(req.getConversationId());
        MessageDeletion deletion = MessageDeletion.builder()
                .tenantId(operator.getTenantId())
                .conversationId(req.getConversationId())
                .accountId(operator.getOperatorId())
                .messageId(req.getMessageId() == null ? 0L : req.getMessageId())
                .deleteType(req.getDeleteType())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        deletionMapper.insert(deletion);
        eventProducer.send(ImEventCode.IM_MESSAGE_DELETED,
                ImMessageDeletedPayload.builder()
                        .conversationId(req.getConversationId())
                        .accountId(operator.getOperatorId())
                        .messageId(deletion.getMessageId())
                        .deleteType(req.getDeleteType())
                        .build());
    }
}
