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
        if (groupId == null || accountId == null) {
            return false;
        }
        return groupMemberMapper.selectCount(Wrappers.<GroupMember>lambdaQuery()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getAccountId, accountId)
                .eq(GroupMember::getStatus, GroupMember.Status.JOINED)) > 0;
    }

    private Group one(Long id) {
        Zssert.notNull(id, ResultCode.ENTITY_NOT_FOUND, "群不存在");
        Group group = getById(id);
        Zssert.notNull(group, ResultCode.ENTITY_NOT_FOUND, "群不存在");
        return group;
    }
}
