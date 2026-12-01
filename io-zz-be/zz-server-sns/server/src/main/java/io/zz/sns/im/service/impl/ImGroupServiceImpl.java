package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.iam.account.AccountApi;
import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImGroupUpsertedPayload;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImGroupService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.redis.lock.DistributedLock;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ImGroupServiceImpl extends ServiceImpl<ImGroupMapper, Group> implements ImGroupService {

    /** 群成员上限（ADR-0016） */
    private static final int MAX_MEMBERS = 10;
    private static final String JOIN_LOCK_SCENE = "sns:im:group:join";

    private final BeanConverter beanConverter;
    private final ImConversationService conversationService;
    private final ImGroupMemberMapper groupMemberMapper;
    private final AccountApi accountApi;
    private final DistributedLock distributedLock;
    private final EventProducer eventProducer;

    @Override
    public List<GroupDTO> list(ListReq req) {
        return list(req.toQueryWrapper()
                        .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromGroup).toList();
    }

    @Override
    public GroupDTO detail(Long id) {
        return beanConverter.fromGroup(one(id));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public GroupDTO upsert(UpsertReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "群请求不能为空");
        Group group = req.getGroup();
        Zssert.notNull(group, ResultCode.INVALID_PARAMS, "群不能为空");
        Zssert.checkStringNotEmpty(group.getName(), ResultCode.INVALID_PARAMS, "群名称不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

        boolean inserted = group.getId() == null;
        if (inserted) {
            group.setOwnerId(operator.getOperatorId());
            group.setStatus(Group.Status.ENABLE);
            group.setMuted(false);
            group.setVersion(0);
            group.setTenantId(operator.getTenantId());
            group.setCreatorId(operator.getOperatorId());
            group.setCreator(operator.getOperatorName());
            save(group);
        } else {
            one(group.getId());
            group.setModifierId(operator.getOperatorId());
            group.setModifier(operator.getOperatorName());
            MybatisPlusHelper.nonNullContent(group, "id");
            updateById(group);
        }

        GroupDTO dto = beanConverter.fromGroup(getById(group.getId()));
        eventProducer.send(ImEventCode.IM_GROUP_UPSERTED,
                ImGroupUpsertedPayload.builder().newValue(dto).build());
        if (inserted) {
            addMembers(AddMembersReq.builder()
                    .groupId(group.getId())
                    .accountIds(Set.of(operator.getOperatorId()))
                    .operator(operator)
                    .build());
            conversationService.ensureGroup(group.getId(), operator);
        }
        return dto;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void addMembers(AddMembersReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "入群请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.checkNotEmpty(req.getAccountIds(), ResultCode.INVALID_PARAMS, "成员不能为空");
        Group group = one(req.getGroupId());
        Zssert.isTrue(group.getStatus() == Group.Status.ENABLE,
                ResultCode.INVALID_PARAMS, "群已禁用");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

        distributedLock.execute(JOIN_LOCK_SCENE, req.getGroupId(), () -> {
            Group locked = one(req.getGroupId());
            Set<Long> incoming = new HashSet<>(req.getAccountIds());
            List<AccountApi.AccountVO> accounts = accountApi.list(
                    AccountApi.ListByIdsReq.builder().ids(incoming).build());
            Zssert.isTrue(accounts != null && accounts.size() == incoming.size(),
                    ResultCode.ENTITY_NOT_FOUND, "账号不存在或不属于当前租户");

            long joined = groupMemberMapper.selectCount(Wrappers.<GroupMember>lambdaQuery()
                    .eq(GroupMember::getGroupId, req.getGroupId())
                    .eq(GroupMember::getStatus, GroupMember.Status.JOINED));
            Set<Long> alreadyJoined = groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                            .eq(GroupMember::getGroupId, req.getGroupId())
                            .eq(GroupMember::getStatus, GroupMember.Status.JOINED))
                    .stream().map(GroupMember::getAccountId).collect(java.util.stream.Collectors.toSet());
            Set<Long> newMembers = new HashSet<>(incoming);
            newMembers.removeAll(alreadyJoined);
            Zssert.isTrue(joined + newMembers.size() <= MAX_MEMBERS,
                    ResultCode.INVALID_PARAMS, "群成员已满（上限 10）");

            int rows = baseMapper.update(Group.builder().version(locked.getVersion() + 1).build(),
                    Wrappers.<Group>lambdaUpdate()
                            .eq(Group::getId, req.getGroupId())
                            .eq(Group::getVersion, locked.getVersion()));
            Zssert.isTrue(rows > 0, ResultCode.OPERATE_TOO_FREQUENTLY, "群成员已变更，请刷新后重试");

            for (Long accountId : newMembers) {
                GroupMember exist = groupMemberMapper.selectOne(Wrappers.<GroupMember>lambdaQuery()
                        .eq(GroupMember::getGroupId, req.getGroupId())
                        .eq(GroupMember::getAccountId, accountId)
                        .last("limit 1"));
                if (exist == null) {
                    groupMemberMapper.insert(GroupMember.builder()
                            .groupId(req.getGroupId())
                            .accountId(accountId)
                            .joinTime(LocalDateTime.now())
                            .status(GroupMember.Status.JOINED)
                            .creatorId(operator.getOperatorId())
                            .creator(operator.getOperatorName())
                            .build());
                } else {
                    exist.setStatus(GroupMember.Status.JOINED);
                    // 重新入群视为新加入，清掉此前的禁言
                    exist.setMuteUntil(null);
                    exist.setModifierId(operator.getOperatorId());
                    exist.setModifier(operator.getOperatorName());
                    MybatisPlusHelper.nonNullContent(exist, "id");
                    groupMemberMapper.updateById(exist);
                }
            }
            eventProducer.send(ImEventCode.IM_GROUP_MEMBERS_CHANGED,
                    ImGroupUpsertedPayload.builder()
                            .newValue(beanConverter.fromGroup(one(req.getGroupId())))
                            .memberIds(new ArrayList<>(newMembers))
                            .build());
        });
    }

    @Override
    public List<GroupMemberDTO> listMembers(Long groupId) {
        Zssert.notNull(groupId, ResultCode.INVALID_PARAMS, "群ID不能为空");
        one(groupId);
        return groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                        .eq(GroupMember::getGroupId, groupId)
                        .eq(GroupMember::getStatus, GroupMember.Status.JOINED)
                        .last("limit 10000"))
                .stream().map(beanConverter::fromGroupMember).toList();
    }

    @Override
    public boolean isMember(Long groupId, Long accountId) {
        return joinedMember(groupId, accountId) != null;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void setMuted(SetMutedReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "禁言请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.notNull(req.getMuted(), ResultCode.INVALID_PARAMS, "禁言状态不能为空");
        Group group = one(req.getGroupId());
        WebOperator operator = operator(req.getOperator());
        requireOwner(group, operator);
        if (Boolean.TRUE.equals(req.getMuted()) == Boolean.TRUE.equals(group.getMuted())) {
            return;
        }
        group.setMuted(req.getMuted());
        bumpVersion(group, operator);
        updateById(group);
        eventProducer.send(ImEventCode.IM_GROUP_UPSERTED,
                ImGroupUpsertedPayload.builder().newValue(beanConverter.fromGroup(one(req.getGroupId()))).build());
        sendNotice(req.getGroupId(), req.getMuted() ? "群主开启了全员禁言" : "群主关闭了全员禁言",
                operator, List.of());
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void removeMembers(RemoveMembersReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "移除成员请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.checkNotEmpty(req.getAccountIds(), ResultCode.INVALID_PARAMS, "成员不能为空");
        Group group = one(req.getGroupId());
        WebOperator operator = operator(req.getOperator());
        requireOwner(group, operator);
        Set<Long> targets = new HashSet<>(req.getAccountIds());
        targets.remove(group.getOwnerId());
        Zssert.checkNotEmpty(targets, ResultCode.INVALID_PARAMS, "不能移除群主");

        List<GroupMember> members = groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                .eq(GroupMember::getGroupId, req.getGroupId())
                .in(GroupMember::getAccountId, targets)
                .eq(GroupMember::getStatus, GroupMember.Status.JOINED));
        if (members.isEmpty()) {
            return;
        }
        for (GroupMember member : members) {
            member.setStatus(GroupMember.Status.QUIT);
            member.setMuteUntil(null);
            member.setModifierId(operator.getOperatorId());
            member.setModifier(operator.getOperatorName());
            MybatisPlusHelper.nonNullContent(member, "id");
            groupMemberMapper.updateById(member);
        }
        bumpVersion(group, operator);
        updateById(group);
        sendNotice(req.getGroupId(),
                operator.getOperatorName() + " 将 " + members.size() + " 位成员移出了群聊",
                operator, members.stream().map(GroupMember::getAccountId).toList());
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void muteMember(MuteMemberReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "禁言请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.notNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "成员账号不能为空");
        Zssert.notNull(req.getDuration(), ResultCode.INVALID_PARAMS, "禁言档位不能为空");
        Group group = one(req.getGroupId());
        WebOperator operator = operator(req.getOperator());
        requireOwner(group, operator);
        Zssert.isTrue(!Objects.equals(group.getOwnerId(), req.getAccountId()),
                ResultCode.INVALID_PARAMS, "不能禁言群主");
        GroupMember member = joinedMember(req.getGroupId(), req.getAccountId());
        Zssert.notNull(member, ResultCode.ENTITY_NOT_FOUND, "群成员不存在");

        LocalDateTime muteUntil = muteUntil(req.getDuration());
        member.setMuteUntil(muteUntil);
        member.setModifierId(operator.getOperatorId());
        member.setModifier(operator.getOperatorName());
        MybatisPlusHelper.nonNullContent(member, "id");
        groupMemberMapper.updateById(member);
        bumpVersion(group, operator);
        updateById(group);

        String tip = muteUntil == null
                ? operator.getOperatorName() + " 解除了账号 " + req.getAccountId() + " 的禁言"
                : operator.getOperatorName() + " 禁言了账号 " + req.getAccountId()
                        + (req.getDuration() == MuteDuration.PERMANENT ? "（永久）" : "");
        sendNotice(req.getGroupId(), tip, operator, List.of(req.getAccountId()));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void quit(QuitReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "退群请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Group group = one(req.getGroupId());
        WebOperator operator = operator(req.getOperator());
        Zssert.isTrue(!Objects.equals(group.getOwnerId(), operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "群主不可退出群聊");
        GroupMember member = joinedMember(req.getGroupId(), operator.getOperatorId());
        Zssert.notNull(member, ResultCode.INVALID_PARAMS, "当前账号不在群内");

        member.setStatus(GroupMember.Status.QUIT);
        member.setMuteUntil(null);
        member.setModifierId(operator.getOperatorId());
        member.setModifier(operator.getOperatorName());
        MybatisPlusHelper.nonNullContent(member, "id");
        groupMemberMapper.updateById(member);
        bumpVersion(group, operator);
        updateById(group);
        sendNotice(req.getGroupId(), operator.getOperatorName() + " 退出了群聊",
                operator, List.of(operator.getOperatorId()));
    }

    @Override
    public void checkSendable(Long groupId, Long accountId) {
        Zssert.notNull(groupId, ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.notNull(accountId, ResultCode.INVALID_PARAMS, "当前账号不能为空");
        Group group = one(groupId);
        GroupMember member = joinedMember(groupId, accountId);
        Zssert.notNull(member, ResultCode.INVALID_PARAMS, "当前账号不在群内");
        Zssert.isTrue(!Boolean.TRUE.equals(group.getMuted())
                        || Objects.equals(group.getOwnerId(), accountId),
                ResultCode.INVALID_PARAMS, "群已开启全员禁言，仅群主可以发言");
        Zssert.isTrue(member.getMuteUntil() == null || member.getMuteUntil().isBefore(LocalDateTime.now()),
                ResultCode.INVALID_PARAMS, "你已被禁言，暂时无法发言");
    }

    private GroupMember joinedMember(Long groupId, Long accountId) {
        if (groupId == null || accountId == null) {
            return null;
        }
        return groupMemberMapper.selectOne(Wrappers.<GroupMember>lambdaQuery()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getAccountId, accountId)
                .eq(GroupMember::getStatus, GroupMember.Status.JOINED)
                .last("limit 1"));
    }

    private WebOperator operator(WebOperator operator) {
        return operator == null ? WebOperator.SYS : operator;
    }

    private void requireOwner(Group group, WebOperator operator) {
        Zssert.isTrue(Objects.equals(group.getOwnerId(), operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "仅群主可操作");
    }

    private void bumpVersion(Group group, WebOperator operator) {
        group.setVersion((group.getVersion() == null ? 0 : group.getVersion()) + 1);
        group.setModifierId(operator.getOperatorId());
        group.setModifier(operator.getOperatorName());
    }

    private LocalDateTime muteUntil(MuteDuration duration) {
        return switch (duration) {
            case NONE -> null;
            case PERMANENT -> LocalDateTime.of(9999, 12, 31, 23, 59, 59);
            default -> LocalDateTime.now().plusMinutes(duration.getMinutes());
        };
    }

    /** 系统提示由事件消费侧落库，避免 group 与 message service 循环依赖 */
    private void sendNotice(Long groupId, String tip, WebOperator operator, List<Long> memberIds) {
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

    private Group one(Long id) {
        Zssert.notNull(id, ResultCode.ENTITY_NOT_FOUND, "群不存在");
        Group group = getById(id);
        Zssert.notNull(group, ResultCode.ENTITY_NOT_FOUND, "群不存在");
        return group;
    }
}
