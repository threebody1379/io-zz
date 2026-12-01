package io.zz.sns.im.processor.group;

import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class CheckSendableGroupProcessor implements ImGroupProcessor {

    private final ImGroupSupport support;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.CHECK_SENDABLE;
    }

    @Override
    public Object process(Object... args) {
        checkSendable((Long) args[0], (Long) args[1]);
        return null;
    }

    /**
     * 群发言校验：必须在群内；全员禁言只放过群主；个人禁言按绝对时间判断，过期后自动恢复。
     */
    public void checkSendable(Long groupId, Long accountId) {
        Zssert.notNull(groupId, ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.notNull(accountId, ResultCode.INVALID_PARAMS, "当前账号不能为空");
        Group group = support.one(groupId);
        GroupMember member = support.joinedMember(groupId, accountId);
        Zssert.notNull(member, ResultCode.INVALID_PARAMS, "当前账号不在群内");
        Zssert.isTrue(!Boolean.TRUE.equals(group.getMuted())
                        || Objects.equals(group.getOwnerId(), accountId),
                ResultCode.INVALID_PARAMS, "群已开启全员禁言，仅群主可以发言");
        Zssert.isTrue(member.getMuteUntil() == null || member.getMuteUntil().isBefore(LocalDateTime.now()),
                ResultCode.INVALID_PARAMS, "你已被禁言，暂时无法发言");
    }
}
