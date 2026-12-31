package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.im.dao.ImMessagePinMapper;
import io.zz.sns.im.entity.ImMessagePin;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImMessagePinUpsertedPayload;
import io.zz.sns.im.service.ImMessagePinService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ImMessagePinServiceImpl extends ServiceImpl<ImMessagePinMapper, ImMessagePin>
        implements ImMessagePinService {

    private static final String ENABLED = "ENABLE";
    private static final String DISABLED = "DISABLE";

    private final ImMessageService messageService;
    private final EventProducer eventProducer;

    @Override
    public List<ImMessagePin> list(ListReq req) {
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        LambdaQueryWrapper<ImMessagePin> wrapper = Wrappers.<ImMessagePin>lambdaQuery()
                .eq(ImMessagePin::getTenantId, operator.getTenantId())
                .eq(ImMessagePin::getAccountId, operator.getOperatorId())
                .eq(ImMessagePin::getStatus, ENABLED)
                .eq(req.getConversationId() != null, ImMessagePin::getConversationId, req.getConversationId())
                .orderByDesc(ImMessagePin::getId)
                .last("limit " + Math.min(Optional.ofNullable(req.getLimitSize()).orElse(50), 200));
        return list(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public boolean toggle(ToggleReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "置顶请求不能为空");
        Zssert.notNull(req.getMessageId(), ResultCode.INVALID_PARAMS, "消息ID不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        ImMessageService.MessageDTO message = messageService.requireAccessible(req.getMessageId(), operator);
        ImMessagePin exist = getOne(Wrappers.<ImMessagePin>lambdaQuery()
                .eq(ImMessagePin::getTenantId, operator.getTenantId())
                .eq(ImMessagePin::getAccountId, operator.getOperatorId())
                .eq(ImMessagePin::getMessageId, req.getMessageId())
                .last("limit 1"));

        boolean pinned = exist == null || !ENABLED.equals(exist.getStatus());
        ImMessagePin record = snapshot(message, operator);
        record.setStatus(pinned ? ENABLED : DISABLED);
        if (exist == null) {
            save(record);
        } else {
            record.setId(exist.getId());
            record.setModifierId(operator.getOperatorId());
            record.setModifier(operator.getOperatorName());
            Zssert.isTrue(MybatisPlusHelper.nonNullContent(record, "id"),
                    ResultCode.INVALID_PARAMS, "置顶内容不能为空");
            updateById(record);
        }
        eventProducer.send(ImEventCode.IM_MESSAGE_PIN_UPSERTED,
                ImMessagePinUpsertedPayload.builder()
                        .tenantId(operator.getTenantId())
                        .accountId(operator.getOperatorId())
                        .conversationId(message.getConversationId())
                        .messageId(req.getMessageId())
                        .pinned(pinned)
                        .build());
        return pinned;
    }

    private ImMessagePin snapshot(ImMessageService.MessageDTO message, WebOperator operator) {
        return ImMessagePin.builder()
                .tenantId(operator.getTenantId())
                .accountId(operator.getOperatorId())
                .messageId(message.getId())
                .conversationId(message.getConversationId())
                .senderId(message.getSenderId())
                .senderName(message.getSenderName())
                .messageType(message.getMessageType())
                .content(message.getContent())
                .sendTime(message.getSendTime())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
    }
}
