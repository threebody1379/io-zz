package io.zz.mdm.org.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.org.domain.Org;
import io.zz.mdm.org.domain.Org.OrgType;
import io.zz.mdm.org.service.OrgService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 组织主档接口；服务内路径 /org/**，网关前缀 /mdm/**。 */
@RestController
@RequestMapping("/org")
@RequiredArgsConstructor
public class OrgController {
    private final OrgService orgService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> orgTypes = Arrays.stream(OrgType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("orgTypes", orgTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<OrgService.OrgDTO> page(@RequestBody OrgService.PageReq req) {
        return orgService.page(req);
    }

    @PostMapping("/list")
    public List<OrgService.OrgDTO> list(@RequestBody OrgService.ListReq req) {
        return orgService.list(req);
    }

    @PostMapping("/tree")
    public List<OrgService.OrgTreeNodeDTO> tree(@RequestBody OrgService.TreeReq req) {
        return orgService.tree(req);
    }

    @PostMapping("/detail")
    public OrgService.OrgDTO detail(@RequestBody OrgService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        if (req.getNeedPosts() == null) {
            req.setNeedPosts(true);
        }
        return orgService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OrgService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return orgService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        OrgType orgType;
        Long parentId;
        Integer priority;
        String mobile;
        String email;
        String address;
        Long leaderId;
        EnableEnum status;
        /** 组织下岗位 ID：null 不修改，空列表清空，传入列表全量覆盖 */
        List<Long> postIds;
        /** 需要显式置空的实体属性名，如 ["leaderId", "mobile"] */
        List<String> updateNullFields;

        /**
         * 以下为内部服务调用显式传入的操作人信息：
         * 内部调用没有登录上下文，WebOperatorResolver 只会给出 EMPTY，需由请求体补齐。
         */
        Long tenantId;
        Long creatorId;
        String creator;

        public OrgService.UpsertReq toReq(WebOperator operator) {
            WebOperator effective = creatorId == null ? operator : WebOperator.builder()
                    .tenantId(tenantId)
                    .operatorId(creatorId)
                    .operatorName(creator)
                    .build();
            return OrgService.UpsertReq.builder()
                    .org(Org.builder()
                            .id(id)
                            .tenantId(tenantId)
                            .code(code)
                            .name(name)
                            .orgType(orgType)
                            .parentId(parentId)
                            .priority(priority)
                            .mobile(mobile)
                            .email(email)
                            .address(address)
                            .leaderId(leaderId)
                            .status(status)
                            .build())
                    .postIds(postIds)
                    .updateNullFields(updateNullFields)
                    .operator(effective)
                    .build();
        }
    }
}
