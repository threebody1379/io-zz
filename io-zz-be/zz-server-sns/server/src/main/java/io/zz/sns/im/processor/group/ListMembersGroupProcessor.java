package io.zz.sns.im.processor.group;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImGroupMemberMapper;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImGroupService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class ListMembersGroupProcessor implements ImGroupProcessor {

    private final ImGroupMemberMapper groupMemberMapper;
    private final ImGroupSupport support;
    private final BeanConverter beanConverter;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.LIST_MEMBERS;
    }

    @Override
    public Object process(Object... args) {
        return listMembers((Long) args[0]);
    }

    public List<ImGroupService.GroupMemberDTO> listMembers(Long groupId) {
        Zssert.notNull(groupId, ResultCode.INVALID_PARAMS, "群ID不能为空");
        support.one(groupId);
        return groupMemberMapper.selectList(Wrappers.<GroupMember>lambdaQuery()
                        .eq(GroupMember::getGroupId, groupId)
                        .eq(GroupMember::getStatus, GroupMember.Status.JOINED)
                        .last("limit 10000"))
                .stream().map(beanConverter::fromGroupMember).toList();
    }
}
