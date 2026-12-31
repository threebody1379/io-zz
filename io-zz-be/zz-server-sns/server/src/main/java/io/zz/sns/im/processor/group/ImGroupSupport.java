package io.zz.sns.im.processor.group;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImGroupUpsertedPayload;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** 群处理器共用的实体读取、权限校验与事件辅助能力 */
@Component
@RequiredArgsConstructor
public class ImGroupSupport {

    private final ImGroupMapper groupMapper;
    private final ImGroupMemberMapper groupMemberMapper;
    private final ImConversationService conversationService;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    public Group one(Long id) {
        Zssert.notNull(id, ResultCode.ENTITY_NOT_FOUND, "群不存在");
        Group group = groupMapper.selectById(id);
        Zssert.notNull(group, ResultCode.ENTITY_NOT_FOUND, "群不存在");
        return group;
    }

    public GroupMember joinedMember(Long groupId, Long accountId) {
        if (groupId == null || accountId == null) {
            return null;
        }
        return groupMemberMapper.selectOne(Wrappers.<GroupMember>lambdaQuery()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getAccountId, accountId)
                .eq(GroupMember::getStatus, GroupMember.Status.JOINED)
                .last("limit 1"));
    }

    public WebOperator operator(WebOperator operator) {
        return operator == null ? WebOperator.SYS : operator;
    }

    public void requireOwner(Group group, WebOperator operator) {
        Zssert.isTrue(Objects.equals(group.getOwnerId(), operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "仅群主可操作");
    }

    public void bumpVersion(Group group, WebOperator operator) {
        group.setVersion((group.getVersion() == null ? 0 : group.getVersion()) + 1);
        group.setModifierId(operator.getOperatorId());
        group.setModifier(operator.getOperatorName());
    }

    /** 系统提示由事件消费侧落库，避免 group 与 message service 循环依赖 */
    public void sendNotice(Long groupId, String tip, WebOperator operator, List<Long> memberIds) {
        eventProducer.send(ImEventCode.IM_GROUP_MEMBERS_CHANGED,
                ImGroupUpsertedPayload.builder()
                        .conversationId(conversationService.ensureGroup(groupId, operator).getId())
                        .memberIds(memberIds)
                        .tip(tip)
                        .tenantId(operator.getTenantId())
                        .operatorId(operator.getOperatorId())
                        .operatorName(operator.getOperatorName())
                        .build());
    }

    public void sendGroupUpserted(Group group) {
        eventProducer.send(ImEventCode.IM_GROUP_UPSERTED,
                ImGroupUpsertedPayload.builder().newValue(beanConverter.fromGroup(group)).build());
    }

    /** 永久禁言哨兵时间；判断发言时按 isBefore(now) 视为仍然禁言 */
    public LocalDateTime permanentMuteUntil() {
        return LocalDateTime.of(9999, 12, 31, 23, 59, 59);
    }
}
