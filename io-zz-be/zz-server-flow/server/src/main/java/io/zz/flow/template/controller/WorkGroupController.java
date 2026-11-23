package io.zz.flow.template.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.template.entity.WorkGroup;
import io.zz.flow.template.entity.WorkGroupMember;
import io.zz.flow.template.service.WorkGroupService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作组（用户组）管理端接口。
 * <p>
 * 工作组是流程设计器「审批人规则 = 工作组」的数据来源：/list?status=ENABLE 供设计器选择，
 * upsert 时成员为全量覆盖；运行期由 WflowAssigneeExpression 展开为候选审批人。
 * /member-person-ids、/members 为对外契约（见 flow api 模块 WorkGroupApi），供 ticket 等服务校验组成员、自动分派。
 */
@RestController
@RequestMapping("/work-group")
@RequiredArgsConstructor
public class WorkGroupController {
    private final WorkGroupService workGroupService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(WorkGroup.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("features", features, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<WorkGroupService.WorkGroupDTO> page(@RequestBody WorkGroupService.PageReq req) {
        return workGroupService.page(req);
    }

    @PostMapping("/list")
    public List<WorkGroupService.WorkGroupDTO> list(@RequestBody WorkGroupService.ListReq req) {
        return workGroupService.list(req);
    }

    /** 按组ID批量取启用组成员，供 ticket 等服务通过 WorkGroupApi 校验认领权限 */
    @PostMapping("/member-person-ids")
    public List<Long> memberPersonIds(@RequestBody MemberPersonIdsReq req) {
        return workGroupService.memberPersonIds(req.getGroupIds());
    }

    /** 按组ID批量取启用组成员（含姓名），供 ticket 自动分派回填处理人 */
    @PostMapping("/members")
    public List<MemberVO> members(@RequestBody MemberPersonIdsReq req) {
        List<WorkGroupService.WorkGroupDTO> groups = workGroupService.list(WorkGroupService.ListReq.builder()
                .ids(req.getGroupIds())
                .status(EnableEnum.ENABLE)
                .needMembers(true)
                .limitSize(10000)
                .build());
        Map<Long, MemberVO> dedup = new LinkedHashMap<>();
        for (WorkGroupService.WorkGroupDTO group : groups) {
            if (group.getMembers() == null) {
                continue;
            }
            for (WorkGroupMember member : group.getMembers()) {
                if (member.getPersonId() == null) {
                    continue;
                }
                dedup.putIfAbsent(member.getPersonId(), MemberVO.builder()
                        .groupId(group.getId())
                        .personId(member.getPersonId())
                        .personName(member.getPersonName())
                        .build());
            }
        }
        return new ArrayList<>(dedup.values());
    }

    @PostMapping("/detail")
    public WorkGroupService.WorkGroupDTO detail(@RequestBody WorkGroupService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedMembers(true);
        return workGroupService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public WorkGroupService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return workGroupService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody WorkGroupService.StatReq req) {
        return workGroupService.stat(req);
    }

    @Data
    static class MemberPersonIdsReq {
        Set<Long> groupIds;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class MemberVO {
        private Long groupId;
        private Long personId;
        private String personName;
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String description;
        Integer priority;
        EnableEnum status;
        /** 成员全量覆盖：传 null 不改成员；传空集合清空；传集合替换 */
        List<WorkGroupMember> members;
        Set<WorkGroup.Feature> enabledFeatures;
        Set<WorkGroup.Feature> disabledFeatures;

        public WorkGroupService.UpsertReq toReq(WebOperator operator) {
            return WorkGroupService.UpsertReq.builder()
                    .group(WorkGroup.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .description(description)
                            .priority(priority)
                            .status(status)
                            .build())
                    .members(members)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新工作组")
                    .operator(operator)
                    .build();
        }
    }
}
