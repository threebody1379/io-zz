package io.zz.iam.permission.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.iam.permission.entity.Resource;
import io.zz.iam.permission.service.ResourceService;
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
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 资源Controller
 */
@RestController
@RequestMapping("/resource")
@RequiredArgsConstructor
public class ResourceController {
    private final ResourceService resourceService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of(
                "resourceTypes", Arrays.stream(Resource.ResourceType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "features", Arrays.stream(Resource.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<ResourceService.ResourceDTO> page(@RequestBody ResourceService.PageReq req) {
        return resourceService.page(req);
    }

    @PostMapping("/list")
    public List<ResourceService.ResourceDTO> list(@RequestBody ResourceService.ListReq req) {
        return resourceService.list(req);
    }

    @PostMapping("/tree")
    public List<ResourceService.ResourceTreeNodeDTO> tree(@RequestBody ResourceService.TreeReq req) {
        return resourceService.tree(req);
    }

    @PostMapping("/detail")
    public ResourceService.ResourceDTO detail(@RequestBody ResourceService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return resourceService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ResourceService.StatReq req) {
        return resourceService.stat(req);
    }

    @PostMapping("/upsert")
    public ResourceService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return resourceService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String name;
        Long parentId;
        Long appId;
        Integer priority;
        String icon;
        String path;
        Map<String, Object> params;
        Resource.ResourceType resourceType;
        String permission;
        EnableEnum status;
        Set<Resource.Feature> enabledFeatures;
        Set<Resource.Feature> disabledFeatures;

        public ResourceService.UpsertReq toReq(WebOperator operator) {
            return ResourceService.UpsertReq.builder()
                    .resource(Resource.builder()
                            .id(id)
                            .name(name)
                            .parentId(parentId)
                            .appId(appId)
                            .priority(priority)
                            .icon(icon)
                            .path(path)
                            .params(params)
                            .resourceType(resourceType)
                            .permission(permission)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .operator(operator)
                    .build();
        }
    }
}
