package io.zz.sns.im.processor.group;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.service.ImGroupService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class RemoveMembersGroupProcessor implements ImGroupProcessor {

    private final ImGroupMapper groupMapper;
    private final ImGroupMemberMapper groupMemberMapper;
    private final ImGroupSupport support;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.REMOVE_MEMBERS;
    }

    @Override
    public Object process(Object... args) {
        removeMembers((ImGroupService.RemoveMembersReq) args[0]);
        return null;
    }

    public void removeMembers(ImGroupService.RemoveMembersReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "移除成员请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.checkNotEmpty(req.getAccountIds(), ResultCode.INVALID_PARAMS, "成员不能为空");
        Group group = support.one(req.getGroupId());
        WebOperator operator = support.operator(req.getOperator());
        support.requireOwner(group, operator);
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
        support.bumpVersion(group, operator);
        groupMapper.updateById(group);
        support.sendNotice(req.getGroupId(),
                operator.getOperatorName() + " 将 " + members.size() + " 位成员移出了群聊",
                operator, members.stream().map(GroupMember::getAccountId).toList());
    }
}
