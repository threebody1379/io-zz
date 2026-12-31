package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.dao.ConversationMapper;
import io.zz.sns.external.entity.Conversation;
import io.zz.sns.external.event.inner.MessageEventCode;
import io.zz.sns.external.event.inner.payload.ConversationUpsertedPayload;
import io.zz.sns.external.service.BeanConverter;
import io.zz.sns.external.service.ConversationService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ConversationServiceImpl extends ServiceImpl<ConversationMapper, Conversation>
        implements ConversationService {

    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    public IPage<ConversationDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("lastMessageTime__DESC"));
        }
        return page(PageConverter.toMybatis(req, Conversation.class), req.toQueryWrapper())
                .convert(beanConverter::fromConversation);
    }

    @Override
    public List<ConversationDTO> list(ListReq req) {
        return list(req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromConversation).toList();
    }

    @Override
    public ConversationDTO detail(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "会话ID不能为空");
        return list(ListReq.builder().id(id).limitSize(1).build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ConversationDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "会话信息不能为空");
        Conversation conversation = req.getConversation();
        Zssert.checkNonNull(conversation, "会话信息不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

        ConversationDTO exist;
        boolean insert;
        if (conversation.getId() != null) {
            exist = detail(conversation.getId());
            insert = false;
        } else {
            Zssert.checkNonNull(conversation.getPlatform(), ResultCode.INVALID_PARAMS, "平台不能为空");
            Zssert.checkNonNull(conversation.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
            Zssert.checkStringNotEmpty(conversation.getPlatformConversationId(),
                    ResultCode.INVALID_PARAMS, "平台会话ID不能为空");
            exist = list(ListReq.builder()
                    .accountId(conversation.getAccountId())
                    .platform(conversation.getPlatform())
                    .platformConversationId(conversation.getPlatformConversationId())
                    .limitSize(1)
                    .build()).stream().findFirst().orElse(null);
            insert = exist == null;
        }

        if (!insert) {
            // 身份字段创建后不可改，否则会话与账号 / 对端粉丝脱节
            Zssert.check(conversation.getPlatform() == null || conversation.getPlatform() == exist.getPlatform(),
                    ResultCode.INVALID_PARAMS, "平台不能修改");
            Zssert.check(conversation.getAccountId() == null
                            || conversation.getAccountId().equals(exist.getAccountId()),
                    ResultCode.INVALID_PARAMS, "账号不能修改");
            Zssert.check(conversation.getPlatformConversationId() == null
                            || conversation.getPlatformConversationId().equals(exist.getPlatformConversationId()),
                    ResultCode.INVALID_PARAMS, "平台会话ID不能修改");
            conversation.setId(exist.getId());
            conversation.setModifier(operator.getOperatorName());
            conversation.setModifierId(operator.getOperatorId());
            boolean changed = MybatisPlusHelper.nonNullContent(conversation, "id") && updateById(conversation);
            ConversationDTO upserted = detail(exist.getId());
            if (changed) {
                publish(upserted, exist);
            }
            return upserted;
        }

        if (conversation.getStatus() == null) {
            conversation.setStatus(Conversation.ConversationStatus.OPEN);
        }
        if (conversation.getUnreadCount() == null) {
            conversation.setUnreadCount(0);
        }
        conversation.setCreator(operator.getOperatorName());
        conversation.setCreatorId(operator.getOperatorId());
        conversation.setModifier(operator.getOperatorName());
        conversation.setModifierId(operator.getOperatorId());
        try {
            save(conversation);
        } catch (DuplicateKeyException e) {
            // 并发下先查后插拦不住重码，唯一键冲突按幂等处理：回查已有会话
            exist = list(ListReq.builder()
                    .accountId(conversation.getAccountId())
                    .platform(conversation.getPlatform())
                    .platformConversationId(conversation.getPlatformConversationId())
                    .limitSize(1)
                    .build()).stream().findFirst().orElse(null);
            if (exist == null) {
                throw ResultCode.INVALID_PARAMS.toException("会话写入失败");
            }
            return exist;
        }
        ConversationDTO upserted = detail(conversation.getId());
        publish(upserted, null);
        return upserted;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ConversationDTO markRead(MarkReadReq req) {
        Zssert.checkNonNull(req, "已读请求不能为空");
        ConversationDTO exist = detail(req.getId());
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        UpdateWrapper<Conversation> updater = Wrappers.<Conversation>update().eq("id", req.getId())
                .set("last_read_message_id", StringUtils.defaultIfBlank(req.getLastReadMessageId(), null))
                .set("unread_count", 0)
                .set("modifier", operator.getOperatorName())
                .set("modifier_id", operator.getOperatorId());
        boolean changed = update(updater);
        ConversationDTO upserted = detail(req.getId());
        if (changed && (!java.util.Objects.equals(upserted.getLastReadMessageId(), exist.getLastReadMessageId())
                || !java.util.Objects.equals(upserted.getUnreadCount(), exist.getUnreadCount()))) {
            publish(upserted, exist);
        }
        return upserted;
    }

    private void publish(ConversationDTO newValue, ConversationDTO oldValue) {
        eventProducer.send(MessageEventCode.CONVERSATION_UPSERTED,
                ConversationUpsertedPayload.builder().newValue(newValue).oldValue(oldValue).build());
    }
}
