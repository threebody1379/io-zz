package io.zz.sns.im.processor.message;

import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ForwardMessageProcessor implements ImMessageProcessor {

    /** 单次转发上限，避免一次请求占用过多发送配额 */
    private static final int MAX_FORWARD_COUNT = 20;

    private final ImMessageSupport support;
    private final SendMessageProcessor sendProcessor;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.FORWARD;
    }

    @Override
    public Object process(Object... args) {
        return forward((ImMessageService.ForwardReq) args[0]);
    }

    public List<ImMessageService.MessageDTO> forward(ImMessageService.ForwardReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "转发请求不能为空");
        Zssert.notNull(req.getTargetConversationId(), ResultCode.INVALID_PARAMS, "目标会话ID不能为空");
        Zssert.checkNotEmpty(req.getMessageIds(), ResultCode.INVALID_PARAMS, "请选择要转发的消息");
        Zssert.isTrue(req.getMessageIds().size() <= MAX_FORWARD_COUNT,
                ResultCode.INVALID_PARAMS, "单次最多转发 20 条消息");
        WebOperator operator = support.operator(req.getOperator());
        // 先校验所有源消息可见，避免部分成功
        List<ImMessageService.MessageDTO> sources = req.getMessageIds().stream().distinct()
                .map(id -> support.requireAccessible(id, operator))
                .toList();
        List<ImMessageService.MessageDTO> result = new ArrayList<>(sources.size());
        for (ImMessageService.MessageDTO source : sources) {
            Zssert.isTrue(source.getMessageType() != null && source.getMessageType().sendable(),
                    ResultCode.INVALID_PARAMS, "系统消息不支持转发");
            Map<String, Object> content = source.getContent() == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(source.getContent());
            content.put("forwardFrom", source.getSenderName());
            result.add(sendProcessor.send(ImMessageService.SendReq.builder()
                    .conversationId(req.getTargetConversationId())
                    .receiverId(req.getReceiverId())
                    .messageType(source.getMessageType())
                    .content(content)
                    .clientMsgId(UUID.randomUUID().toString().replace("-", ""))
                    .operator(operator)
                    .build()));
        }
        return result;
    }
}
