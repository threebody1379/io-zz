package io.zz.sns.im.controller;

import io.zz.sns.im.entity.Group;
import io.zz.sns.im.service.ImGroupService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/im/group")
@RequiredArgsConstructor
public class ImGroupController {

    private final ImGroupService groupService;

    @PostMapping("/list")
    public List<ImGroupService.GroupDTO> list(@RequestBody ImGroupService.ListReq req) {
        return groupService.list(req);
    }

    @PostMapping("/detail")
    public ImGroupService.GroupDTO detail(@RequestBody DetailReq req) {
        Zssert.notNull(req.getId(), ResultCode.ENTITY_NOT_FOUND, "群不存在");
        return groupService.detail(req.getId());
    }

    @PostMapping("/upsert")
    public ImGroupService.GroupDTO upsert(@RequestBody UpsertReq req, WebOperator operator) {
        return groupService.upsert(req.toReq(operator));
    }

    @PostMapping("/members")
    public List<ImGroupService.GroupMemberDTO> members(@RequestBody DetailReq req) {
        Zssert.notNull(req.getId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        return groupService.listMembers(req.getId());
    }

    @PostMapping("/members/add")
    public void addMembers(@RequestBody AddMembersReq req, WebOperator operator) {
        groupService.addMembers(req.toReq(operator));
    }

    /** 群主设置全员禁言 */
    @PostMapping("/mute")
    public void setMuted(@RequestBody SetMutedReq req, WebOperator operator) {
        groupService.setMuted(ImGroupService.SetMutedReq.builder()
                .groupId(req.getGroupId()).muted(req.getMuted()).operator(operator).build());
    }

    /** 群主移除成员 */
    @PostMapping("/members/remove")
    public void removeMembers(@RequestBody RemoveMembersReq req, WebOperator operator) {
        groupService.removeMembers(ImGroupService.RemoveMembersReq.builder()
                .groupId(req.getGroupId()).accountIds(req.getAccountIds()).operator(operator).build());
    }

    /** 群主禁言 / 解除禁言成员 */
    @PostMapping("/members/mute")
    public void muteMember(@RequestBody MuteMemberReq req, WebOperator operator) {
        groupService.muteMember(ImGroupService.MuteMemberReq.builder()
                .groupId(req.getGroupId()).accountId(req.getAccountId())
                .duration(req.getDuration()).operator(operator).build());
    }

    /** 普通成员退群；群主不可退群 */
    @PostMapping("/quit")
    public void quit(@RequestBody QuitReq req, WebOperator operator) {
        groupService.quit(ImGroupService.QuitReq.builder()
                .groupId(req.getGroupId()).operator(operator).build());
    }

    @Data
    static class DetailReq {
        Long id;
    }

    @Data
    static class UpsertReq {
        Long id;
        String name;
        String notice;
        Group.Status status;

        ImGroupService.UpsertReq toReq(WebOperator operator) {
            return ImGroupService.UpsertReq.builder()
                    .group(Group.builder()
                            .id(id)
                            .name(name)
                            .notice(notice)
                            .status(status)
                            .build())
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class AddMembersReq {
        Long groupId;
        Set<Long> accountIds;

        ImGroupService.AddMembersReq toReq(WebOperator operator) {
            return ImGroupService.AddMembersReq.builder()
                    .groupId(groupId)
                    .accountIds(accountIds)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SetMutedReq {
        Long groupId;
        Boolean muted;
    }

    @Data
    static class RemoveMembersReq {
        Long groupId;
        Set<Long> accountIds;
    }

    @Data
    static class MuteMemberReq {
        Long groupId;
        Long accountId;
        ImGroupService.MuteDuration duration;
    }

    @Data
    static class QuitReq {
        Long groupId;
    }
}
