package io.zz.iam.tenant.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.iam.tenant.entity.Tenant;
import io.zz.iam.tenant.service.TenantService;
import org.springframework.validation.annotation.Validated;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 租户Controller
 */
@RestController
@RequestMapping("/tenant")
@RequiredArgsConstructor
public class TenantController {
    private final TenantService tenantService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(Tenant.Type.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<TenantService.TenantDTO> page(@RequestBody TenantService.PageReq req) {
        return tenantService.page(req);
    }

    @PostMapping("/list")
    public List<TenantService.TenantDTO> list(@RequestBody TenantService.ListReq req) {
        return tenantService.list(req);
    }

    @PostMapping("/detail")
    public TenantService.TenantDTO detail(@RequestBody TenantService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return tenantService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public TenantService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return tenantService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Tenant.Type type;
        String contact;
        String email;
        String address;
        List<String> websites;
        LocalDateTime expireTime;

        public TenantService.UpsertReq toReq(WebOperator operator) {
            return TenantService.UpsertReq.builder()
                    .tenant(Tenant.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .contact(contact)
                            .email(email)
                            .address(address)
                            .websites(websites)
                            .expireTime(expireTime)
                            .build())
                    .operator(operator)
                    .build();
        }
    }
}
