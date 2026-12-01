package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.im.dao.ImFavoriteMapper;
import io.zz.sns.im.entity.ImFavorite;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImFavoriteUpsertedPayload;
import io.zz.sns.im.service.ImFavoriteService;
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
public class ImFavoriteServiceImpl extends ServiceImpl<ImFavoriteMapper, ImFavorite> implements ImFavoriteService {

    private static final String ENABLED = "ENABLE";
    private static final String DISABLED = "DISABLE";

    private final ImMessageService messageService;
    private final EventProducer eventProducer;

    @Override
    public List<ImFavorite> list(ListReq req) {
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        LambdaQueryWrapper<ImFavorite> wrapper = Wrappers.<ImFavorite>lambdaQuery()
                .eq(ImFavorite::getTenantId, operator.getTenantId())
                .eq(ImFavorite::getAccountId, operator.getOperatorId())
                .eq(ImFavorite::getStatus, ENABLED)
                .eq(req.getId() != null, ImFavorite::getId, req.getId())
                .eq(req.getMessageId() != null, ImFavorite::getMessageId, req.getMessageId())
                .orderByDesc(ImFavorite::getId)
                .last("limit " + Math.min(Optional.ofNullable(req.getLimitSize()).orElse(200), 500));
        return list(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public boolean toggle(ToggleReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "收藏请求不能为空");
        Zssert.notNull(req.getMessageId(), ResultCode.INVALID_PARAMS, "消息ID不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        ImMessageService.MessageDTO message = messageService.requireAccessible(req.getMessageId(), operator);
        ImFavorite exist = getOne(Wrappers.<ImFavorite>lambdaQuery()
                .eq(ImFavorite::getTenantId, operator.getTenantId())
                .eq(ImFavorite::getAccountId, operator.getOperatorId())
                .eq(ImFavorite::getMessageId, req.getMessageId())
                .last("limit 1"));

        boolean favorited = exist == null || !ENABLED.equals(exist.getStatus());
        ImFavorite favorite = snapshot(message, operator);
        favorite.setStatus(favorited ? ENABLED : DISABLED);
        if (exist == null) {
            save(favorite);
        } else {
            favorite.setId(exist.getId());
            favorite.setModifierId(operator.getOperatorId());
            favorite.setModifier(operator.getOperatorName());
            Zssert.isTrue(MybatisPlusHelper.nonNullContent(favorite, "id"),
                    ResultCode.INVALID_PARAMS, "收藏内容不能为空");
            updateById(favorite);
        }
        eventProducer.send(ImEventCode.IM_FAVORITE_UPSERTED,
                ImFavoriteUpsertedPayload.builder()
                        .tenantId(operator.getTenantId())
                        .accountId(operator.getOperatorId())
                        .messageId(req.getMessageId())
                        .favorited(favorited)
                        .build());
        return favorited;
    }

    private ImFavorite snapshot(ImMessageService.MessageDTO message, WebOperator operator) {
        return ImFavorite.builder()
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
