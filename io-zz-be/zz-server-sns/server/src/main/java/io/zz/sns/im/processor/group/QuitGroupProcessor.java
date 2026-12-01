package io.zz.sns.im.processor.group;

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

import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class QuitGroupProcessor implements ImGroupProcessor {

    private final ImGroupMapper groupMapper;
    private final ImGroupMemberMapper groupMemberMapper;
    private final ImGroupSupport support;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.QUIT;
    }

    @Override
    public Object process(Object... args) {
        quit((ImGroupService.QuitReq) args[0]);
        return null;
    }

    public void quit(ImGroupService.QuitReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "退群请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Group group = support.one(req.getGroupId());
        WebOperator operator = support.operator(req.getOperator());
        Zssert.isTrue(!Objects.equals(group.getOwnerId(), operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "群主不可退出群聊");
        GroupMember member = support.joinedMember(req.getGroupId(), operator.getOperatorId());
        Zssert.notNull(member, ResultCode.INVALID_PARAMS, "当前账号不在群内");

        member.setStatus(GroupMember.Status.QUIT);
        member.setMuteUntil(null);
        member.setModifierId(operator.getOperatorId());
        member.setModifier(operator.getOperatorName());
        MybatisPlusHelper.nonNullContent(member, "id");
        groupMemberMapper.updateById(member);
        support.bumpVersion(group, operator);
        groupMapper.updateById(group);
        support.sendNotice(req.getGroupId(), operator.getOperatorName() + " 退出了群聊",
                operator, List.of(operator.getOperatorId()));
    }
}
