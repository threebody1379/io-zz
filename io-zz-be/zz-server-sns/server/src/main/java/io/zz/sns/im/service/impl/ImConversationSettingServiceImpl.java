package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.dao.ImConversationSettingMapper;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.ConversationSetting;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImConversationSettingUpsertedPayload;
import io.zz.sns.im.service.ImConversationSettingService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ImConversationSettingServiceImpl
        extends ServiceImpl<ImConversationSettingMapper, ConversationSetting>
        implements ImConversationSettingService {

    private final ImConversationMapper conversationMapper;
    private final ImGroupMemberMapper groupMemberMapper;
    private final EventProducer eventProducer;

    @Override
    public SettingDTO get(Long conversationId, Long accountId) {
        ConversationSetting setting = getOne(Wrappers.<ConversationSetting>lambdaQuery()
                .eq(ConversationSetting::getConversationId, conversationId)
                .eq(ConversationSetting::getAccountId, accountId)
                .last("limit 1"));
        return toDTO(setting, conversationId);
    }

    @Override
    public Map<Long, SettingDTO> mapByConversationIds(Collection<Long> conversationIds, Long accountId) {
        Map<Long, SettingDTO> result = new HashMap<>();
        if (conversationIds == null || conversationIds.isEmpty() || accountId == null) {
            return result;
        }
        for (Long conversationId : conversationIds) {
            result.put(conversationId, defaultDTO(conversationId));
        }
        List<ConversationSetting> settings = list(Wrappers.<ConversationSetting>lambdaQuery()
                .in(ConversationSetting::getConversationId, conversationIds)
                .eq(ConversationSetting::getAccountId, accountId));
        settings.forEach(setting -> result.put(setting.getConversationId(), toDTO(setting, setting.getConversationId())));
        return result;
    }

    @Override
    public boolean isBlocked(Long conversationId, Long accountId) {
        return Boolean.TRUE.equals(get(conversationId, accountId).getBlocked());
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public SettingDTO upsert(UpsertReq req, WebOperator operator) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "设置请求不能为空");
        Zssert.notNull(operator, ResultCode.INVALID_PARAMS, "当前账号不能为空");
        requireConversationAccess(req, operator.getOperatorId());

        SettingDTO current = get(req.getConversationId(), operator.getOperatorId());
        if (req.getMuted() != null) {
            current.setMuted(req.getMuted());
        }
        if (req.getPinned() != null) {
            current.setPinned(req.getPinned());
        }
        if (req.getBlocked() != null) {
            current.setBlocked(req.getBlocked());
        }
        if (req.getRemark() != null) {
            current.setRemark(StringUtils.trimToEmpty(req.getRemark()));
        }

        ConversationSetting existing = getOne(Wrappers.<ConversationSetting>lambdaQuery()
                .eq(ConversationSetting::getConversationId, req.getConversationId())
                .eq(ConversationSetting::getAccountId, operator.getOperatorId())
                .last("limit 1"));
        ConversationSetting entity = existing == null
                ? ConversationSetting.builder()
                        .conversationId(req.getConversationId())
                        .accountId(operator.getOperatorId())
                        .creatorId(operator.getOperatorId())
                        .creator(operator.getOperatorName())
                        .build()
                : existing;
        entity.setMuted(current.getMuted());
        entity.setPinned(current.getPinned());
        entity.setBlocked(current.getBlocked());
        entity.setRemark(current.getRemark());
        if (existing == null) {
            save(entity);
        } else {
            Zssert.isTrue(MybatisPlusHelper.nonNullContent(entity, "id"),
                    ResultCode.INVALID_PARAMS, "设置记录ID不能为空");
            entity.setModifierId(operator.getOperatorId());
            entity.setModifier(operator.getOperatorName());
            updateById(entity);
        }

        eventProducer.send(ImEventCode.IM_CONVERSATION_SETTING_UPSERTED,
                ImConversationSettingUpsertedPayload.builder()
                        .conversationId(current.getConversationId())
                        .accountId(operator.getOperatorId())
                        .muted(current.getMuted())
                        .pinned(current.getPinned())
                        .blocked(current.getBlocked())
                        .remark(current.getRemark())
                        .build());
        return current;
    }

    private void requireConversationAccess(UpsertReq req, Long accountId) {
        Zssert.notNull(req.getConversationId(), ResultCode.INVALID_PARAMS, "会话ID不能为空");
        Conversation conversation = conversationMapper.selectById(req.getConversationId());
        Zssert.notNull(conversation, ResultCode.ENTITY_NOT_FOUND, "会话不存在");
        if (conversation.getType() == Conversation.Type.PRIVATE) {
            Zssert.isTrue(Objects.equals(conversation.getAccountA(), accountId)
                            || Objects.equals(conversation.getAccountB(), accountId),
                    ResultCode.INVALID_PARAMS, "当前账号不属于该会话");
            return;
        }
        Zssert.isTrue(req.getBlocked() == null && req.getRemark() == null,
                ResultCode.INVALID_PARAMS, "群聊仅支持消息免打扰与会话置顶");
        Zssert.isTrue(groupMemberMapper.selectCount(Wrappers.<GroupMember>lambdaQuery()
                        .eq(GroupMember::getGroupId, conversation.getGroupId())
                        .eq(GroupMember::getAccountId, accountId)
                        .eq(GroupMember::getStatus, GroupMember.Status.JOINED)) > 0,
                ResultCode.INVALID_PARAMS, "当前账号不在群内");
    }

    private SettingDTO toDTO(ConversationSetting setting, Long conversationId) {
        if (setting == null) {
            return defaultDTO(conversationId);
        }
        return SettingDTO.builder()
                .conversationId(conversationId)
                .muted(Boolean.TRUE.equals(setting.getMuted()))
                .pinned(Boolean.TRUE.equals(setting.getPinned()))
                .blocked(Boolean.TRUE.equals(setting.getBlocked()))
                .remark(StringUtils.defaultString(setting.getRemark()))
                .build();
    }

    private SettingDTO defaultDTO(Long conversationId) {
        return SettingDTO.builder()
                .conversationId(conversationId)
                .muted(false)
                .pinned(false)
                .blocked(false)
                .remark("")
                .build();
    }
}
