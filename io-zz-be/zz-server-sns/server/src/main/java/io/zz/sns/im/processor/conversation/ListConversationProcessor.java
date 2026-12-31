package io.zz.sns.im.processor.conversation;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImConversationSettingService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ListConversationProcessor implements ImConversationProcessor {

    private final ImConversationMapper conversationMapper;
    private final ImConversationSupport support;
    private final ImConversationSettingService settingService;
    private final ImGroupMapper groupMapper;
    private final ImGroupMemberMapper groupMemberMapper;
    private final BeanConverter beanConverter;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.LIST;
    }

    @Override
    public Object process(Object... args) {
        return list((ImConversationService.ListReq) args[0]);
    }

    /** 会话列表：先过滤已退群的会话，再批量装配未读数、会话设置与群上下文，避免逐条查询。 */
    public List<ImConversationService.ConversationDTO> list(ImConversationService.ListReq req) {
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();
        List<ImConversationService.ConversationDTO> result = conversationMapper
                .selectList(req.toQueryWrapper()
                        .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromConversation).toList();
        Set<Long> joinedGroupIds = groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                        .eq(GroupMember::getAccountId, operator.getOperatorId())
                        .eq(GroupMember::getStatus, GroupMember.Status.JOINED)
                        .last("limit 10000"))
                .stream().map(GroupMember::getGroupId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        // 退群 / 被移除后不再展示该群会话
        result = result.stream()
                .filter(item -> item.getType() != Conversation.Type.GROUP
                        || joinedGroupIds.contains(item.getGroupId()))
                .toList();
        result.forEach(item -> item.setUnreadCount(support.unreadCount(item, operator)));
        Map<Long, ImConversationSettingService.SettingDTO> settings = settingService.mapByConversationIds(
                result.stream().map(ImConversationService.ConversationDTO::getId).toList(), operator.getOperatorId());
        Set<Long> groupIds = result.stream()
                .filter(item -> item.getType() == Conversation.Type.GROUP)
                .map(ImConversationService.ConversationDTO::getGroupId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Group> groups = groupIds.isEmpty() ? Map.of()
                : groupMapper.selectBatchIds(groupIds).stream()
                        .collect(Collectors.toMap(Group::getId, item -> item, (a, b) -> a));
        Map<Long, GroupMember> myMembers = groupIds.isEmpty() ? Map.of()
                : groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                                .in(GroupMember::getGroupId, groupIds)
                                .eq(GroupMember::getAccountId, operator.getOperatorId())
                                .eq(GroupMember::getStatus, GroupMember.Status.JOINED))
                        .stream().collect(Collectors.toMap(GroupMember::getGroupId, item -> item, (a, b) -> a));
        result.forEach(item -> {
            ImConversationSettingService.SettingDTO setting = settings.get(item.getId());
            if (setting != null) {
                item.setMuted(setting.getMuted());
                item.setPinned(setting.getPinned());
                item.setBlocked(setting.getBlocked());
                item.setRemark(setting.getRemark());
            }
            if (item.getType() == Conversation.Type.GROUP) {
                Group group = groups.get(item.getGroupId());
                if (group != null) {
                    item.setGroupOwnerId(group.getOwnerId());
                    item.setGroupMuted(Boolean.TRUE.equals(group.getMuted()));
                }
                GroupMember mine = myMembers.get(item.getGroupId());
                if (mine != null) {
                    item.setMemberMuteUntil(mine.getMuteUntil());
                }
            }
        });
        return result;
    }
}
