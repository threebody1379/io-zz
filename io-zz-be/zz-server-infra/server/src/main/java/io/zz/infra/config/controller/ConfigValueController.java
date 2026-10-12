package io.zz.infra.config.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.config.entity.ConfigValue;
import io.zz.infra.config.service.ConfigValueService;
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

@RestController
@RequestMapping("/config-value")
@RequiredArgsConstructor
public class ConfigValueController {
    private final ConfigValueService configValueService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> valueTypes = Arrays.stream(ConfigValue.ValueType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("status", status, "valueTypes", valueTypes);
    }

    @PostMapping("/page")
    public IPage<ConfigValueService.ConfigValueDTO> page(@RequestBody ConfigValueService.PageReq req) {
        return configValueService.page(req);
    }

    @PostMapping("/list")
    public List<ConfigValueService.ConfigValueDTO> list(@RequestBody ConfigValueService.ListReq req) {
        return configValueService.list(req);
    }

    @PostMapping("/detail")
    public ConfigValueService.ConfigValueDTO detail(@RequestBody ConfigValueService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return configValueService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /**
     * 树形结构：按 parentId 组装层级，configId 必填（避免跨配置混树）。
     */
    @PostMapping("/tree")
    public List<ConfigValueService.ConfigValueTreeNodeDTO> tree(@RequestBody ConfigValueService.TreeReq req) {
        return configValueService.tree(req);
    }

    @PostMapping("/upsert")
    public ConfigValueService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return configValueService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long parentId;
        Long configId;
        String code;
        String value;
        ConfigValue.ValueType valueType;
        Integer priority;
        EnableEnum status;
        String remark;

        public ConfigValueService.UpsertReq toReq(WebOperator operator) {
            return ConfigValueService.UpsertReq.builder()
                    .configValue(ConfigValue.builder()
                            .id(id)
                            .parentId(parentId)
                            .configId(configId)
                            .code(code)
                            .value(value)
                            .valueType(valueType)
                            .priority(priority)
                            .status(status)
                            .remark(remark)
                            .build())
                    .scene("更新配置项")
                    .operator(operator)
                    .build();
        }
    }
}
