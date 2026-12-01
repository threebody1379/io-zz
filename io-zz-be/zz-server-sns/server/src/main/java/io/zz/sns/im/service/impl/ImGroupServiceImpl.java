package io.zz.sns.im.service.impl;

import io.zz.sns.im.processor.group.ImGroupAction;
import io.zz.sns.im.processor.group.ImGroupProcessorRegistry;
import io.zz.sns.im.service.ImGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 群服务门面：只保留接口签名与事务边界，具体操作由 {@link ImGroupProcessorRegistry} 路由到处理器。
 */
@Service
@RequiredArgsConstructor
public class ImGroupServiceImpl implements ImGroupService {

    private final ImGroupProcessorRegistry registry;

    @Override
    public List<GroupDTO> list(ListReq req) {
        return registry.execute(ImGroupAction.LIST, req);
    }

    @Override
    public GroupDTO detail(Long id) {
        return registry.execute(ImGroupAction.DETAIL, id);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public GroupDTO upsert(UpsertReq req) {
        return registry.execute(ImGroupAction.UPSERT, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void addMembers(AddMembersReq req) {
        registry.execute(ImGroupAction.ADD_MEMBERS, req);
    }

    @Override
    public List<GroupMemberDTO> listMembers(Long groupId) {
        return registry.execute(ImGroupAction.LIST_MEMBERS, groupId);
    }

    @Override
    public boolean isMember(Long groupId, Long accountId) {
        return registry.execute(ImGroupAction.IS_MEMBER, groupId, accountId);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void setMuted(SetMutedReq req) {
        registry.execute(ImGroupAction.SET_MUTED, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void removeMembers(RemoveMembersReq req) {
        registry.execute(ImGroupAction.REMOVE_MEMBERS, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void muteMember(MuteMemberReq req) {
        registry.execute(ImGroupAction.MUTE_MEMBER, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void quit(QuitReq req) {
        registry.execute(ImGroupAction.QUIT, req);
    }

    @Override
    public void checkSendable(Long groupId, Long accountId) {
        registry.execute(ImGroupAction.CHECK_SENDABLE, groupId, accountId);
    }
}
