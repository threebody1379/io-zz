package io.zz.uc.org.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.uc.org.entity.Org;
import io.zz.uc.org.service.OrgService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 组织部门Controller
 */
@RestController
@RequestMapping("/org")
@RequiredArgsConstructor
public class OrgController {
    private final OrgService orgService;

    @PostMapping("/page")
    public IPage<OrgService.OrgDTO> page(@RequestBody OrgService.PageReq req) {
        return orgService.page(req);
    }

    @PostMapping("/list")
    public List<OrgService.OrgDTO> list(@RequestBody OrgService.ListReq req) {
        return orgService.list(req);
    }

    @PostMapping("/detail")
    public OrgService.OrgDTO detail(@RequestBody OrgService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return orgService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/tree")
    public List<OrgService.OrgTreeNodeDTO> tree(@RequestBody OrgService.TreeReq req) {
        return orgService.tree(req);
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
        Long parentId;
        Integer priority;
        String mobile;
        String email;
        String address;
        Long leaderId;
        EnableEnum status;
        /**
         * 需要置空的字段（Java 属性名，如 leaderId）
         */
        List<String> updateNullFields;

        public OrgService.UpsertReq toReq(WebOperator operator) {
            return OrgService.UpsertReq.builder()
                    .org(Org.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .parentId(parentId)
                            .priority(priority)
                            .mobile(mobile)
                            .email(email)
                            .address(address)
                            .leaderId(leaderId)
                            .status(status)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
