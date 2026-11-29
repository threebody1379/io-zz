package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.dao.MessageMapper;
import io.zz.sns.external.entity.Message;
import io.zz.sns.external.event.inner.MessageEventCode;
import io.zz.sns.external.event.inner.payload.MessageInsertedPayload;
import io.zz.sns.external.service.BeanConverter;
import io.zz.sns.external.service.ConversationService;
import io.zz.sns.external.service.MessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MessageServiceImpl extends ServiceImpl<MessageMapper, Message> implements MessageService {

    private final ConversationService conversationService;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    public IPage<MessageDTO> page(PageReq req) {
        checkConversation(req.getConversationId());
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("sendTime__ASC"));
        }
        return page(PageConverter.toMybatis(req, Message.class), req.toQueryWrapper())
                .convert(beanConverter::fromMessage);
    }

    @Override
    public List<MessageDTO> list(ListReq req) {
        checkConversation(req.getConversationId());
        return list(req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromMessage).toList();
    }

    @Override
    public MessageDTO latestInbound(Long conversationId) {
        checkConversation(conversationId);
        return list(Wrappers.<Message>lambdaQuery()
                        .eq(Message::getConversationId, conversationId)
                        .eq(Message::getDirection, Message.MessageDirection.IN)
                        .orderByDesc(Message::getSendTime)
                        .orderByDesc(Message::getId)
                        .last("limit 1"))
                .stream().findFirst().map(beanConverter::fromMessage).orElse(null);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MessageDTO insert(InsertReq req) {
        Zssert.checkNonNull(req, "消息不能为空");
        Message message = req.getMessage();
        Zssert.checkNonNull(message, "消息不能为空");
        Zssert.checkNonNull(message.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Zssert.checkNonNull(message.getDirection(), ResultCode.INVALID_PARAMS, "消息方向不能为空");
        checkConversation(message.getConversationId());

        // 平台重推或回调重试：按平台消息 ID 幂等，不重复落库
        if (StringUtils.isNotBlank(message.getPlatformMessageId())) {
            MessageDTO exist = list(ListReq.builder()
                    .conversationId(message.getConversationId())
                    .platformMessageId(message.getPlatformMessageId())
                    .limitSize(1)
                    .build()).stream().findFirst().orElse(null);
            if (exist != null) {
                return exist;
            }
        }
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        message.setCreator(operator.getOperatorName());
        message.setCreatorId(operator.getOperatorId());
        save(message);
        MessageDTO inserted = beanConverter.fromMessage(getById(message.getId()));
        eventProducer.send(MessageEventCode.MESSAGE_INSERTED,
                MessageInsertedPayload.builder().newValue(inserted).build());
        return inserted;
    }

    /** 无 tenant_id 子表：先经带租户隔离的父会话确认归属，再查消息 */
    private void checkConversation(Long conversationId) {
        Zssert.checkNonNull(conversationId, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        conversationService.detail(conversationId);
    }
}
