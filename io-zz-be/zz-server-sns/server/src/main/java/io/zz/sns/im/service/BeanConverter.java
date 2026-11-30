package io.zz.sns.im.service;

import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.sns.im.entity.Message;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring", implementationName = "ImBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ImConversationService.ConversationDTO fromConversation(Conversation conversation);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ImMessageService.MessageDTO fromMessage(Message message);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ImGroupService.GroupDTO fromGroup(Group group);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ImGroupService.GroupMemberDTO fromGroupMember(GroupMember groupMember);
}
