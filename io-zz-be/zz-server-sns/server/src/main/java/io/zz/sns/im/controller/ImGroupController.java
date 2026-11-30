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
}
