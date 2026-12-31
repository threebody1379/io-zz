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

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class MuteMemberGroupProcessor implements ImGroupProcessor {

    private final ImGroupMapper groupMapper;
    private final ImGroupMemberMapper groupMemberMapper;
    private final ImGroupSupport support;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.MUTE_MEMBER;
    }

    @Override
    public Object process(Object... args) {
        muteMember((ImGroupService.MuteMemberReq) args[0]);
        return null;
    }

    public void muteMember(ImGroupService.MuteMemberReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "禁言请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.notNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "成员账号不能为空");
        Zssert.notNull(req.getDuration(), ResultCode.INVALID_PARAMS, "禁言档位不能为空");
        Group group = support.one(req.getGroupId());
        WebOperator operator = support.operator(req.getOperator());
        support.requireOwner(group, operator);
        Zssert.isTrue(!Objects.equals(group.getOwnerId(), req.getAccountId()),
                ResultCode.INVALID_PARAMS, "不能禁言群主");
        GroupMember member = support.joinedMember(req.getGroupId(), req.getAccountId());
        Zssert.notNull(member, ResultCode.ENTITY_NOT_FOUND, "群成员不存在");

        LocalDateTime muteUntil = muteUntil(req.getDuration());
        member.setMuteUntil(muteUntil);
        member.setModifierId(operator.getOperatorId());
        member.setModifier(operator.getOperatorName());
        MybatisPlusHelper.nonNullContent(member, "id");
        groupMemberMapper.updateById(member);
        support.bumpVersion(group, operator);
        groupMapper.updateById(group);

        String tip = muteUntil == null
                ? operator.getOperatorName() + " 解除了账号 " + req.getAccountId() + " 的禁言"
                : operator.getOperatorName() + " 禁言了账号 " + req.getAccountId()
                        + (req.getDuration() == ImGroupService.MuteDuration.PERMANENT ? "（永久）" : "");
        support.sendNotice(req.getGroupId(), tip, operator, List.of(req.getAccountId()));
    }

    private LocalDateTime muteUntil(ImGroupService.MuteDuration duration) {
        return switch (duration) {
            case NONE -> null;
            case PERMANENT -> support.permanentMuteUntil();
            default -> LocalDateTime.now().plusMinutes(duration.getMinutes());
        };
    }
}
