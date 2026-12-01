package io.zz.sns.im.processor.group;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.iam.account.AccountApi;
import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.event.inner.ImEventCode;
import io.zz.sns.im.event.inner.payload.ImGroupUpsertedPayload;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImGroupService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.redis.lock.DistributedLock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class AddMembersGroupProcessor implements ImGroupProcessor {

    /** 群成员上限（ADR-0016） */
    private static final int MAX_MEMBERS = 10;
    private static final String JOIN_LOCK_SCENE = "sns:im:group:join";

    private final ImGroupMapper groupMapper;
    private final ImGroupMemberMapper groupMemberMapper;
    private final ImGroupSupport support;
    private final AccountApi accountApi;
    private final DistributedLock distributedLock;
    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.ADD_MEMBERS;
    }

    @Override
    public Object process(Object... args) {
        addMembers((ImGroupService.AddMembersReq) args[0]);
        return null;
    }

    public void addMembers(ImGroupService.AddMembersReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "入群请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.checkNotEmpty(req.getAccountIds(), ResultCode.INVALID_PARAMS, "成员不能为空");
        Group group = support.one(req.getGroupId());
        Zssert.isTrue(group.getStatus() == Group.Status.ENABLE,
                ResultCode.INVALID_PARAMS, "群已禁用");
        WebOperator operator = support.operator(req.getOperator());

        distributedLock.execute(JOIN_LOCK_SCENE, req.getGroupId(), () -> {
            // 分布式锁 + 二次计数 + group.version CAS：防止并发入群突破 10 人上限
            Group locked = support.one(req.getGroupId());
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
                    .stream().map(GroupMember::getAccountId).collect(Collectors.toSet());
            Set<Long> newMembers = new HashSet<>(incoming);
            newMembers.removeAll(alreadyJoined);
            Zssert.isTrue(joined + newMembers.size() <= MAX_MEMBERS,
                    ResultCode.INVALID_PARAMS, "群成员已满（上限 10）");

            int rows = groupMapper.update(Group.builder().version(locked.getVersion() + 1).build(),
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
                            .newValue(beanConverter.fromGroup(support.one(req.getGroupId())))
                            .memberIds(new ArrayList<>(newMembers))
                            .build());
        });
    }
}
