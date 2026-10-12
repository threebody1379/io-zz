package io.zz.agent.model.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.model.entity.Model;
import io.zz.agent.model.service.ModelService;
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

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 凭证模型。
 */
@RestController
@RequestMapping("/model")
@RequiredArgsConstructor
public class ModelController {
    private final ModelService credentialModelService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("features", Arrays.stream(Model.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "types", Arrays.stream(Model.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<ModelService.ModelDTO> page(@RequestBody ModelService.PageReq req) {
        return credentialModelService.page(req);
    }

    @PostMapping("/list")
    public List<ModelService.ModelDTO> list(@RequestBody ModelService.ListReq req) {
        return credentialModelService.list(req);
    }

    @PostMapping("/detail")
    public ModelService.ModelDTO detail(@RequestBody ModelService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return credentialModelService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ModelService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return credentialModelService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long credentialId;
        String code;
        String name;
        Model.Type type;
        BigDecimal defaultTemperature;
        BigDecimal defaultTopP;
        Integer maxContextTokens;
        Integer weight;
        EnableEnum status;
        Set<Model.Feature> enabledFeatures;
        Set<Model.Feature> disabledFeatures;

        public ModelService.UpsertReq toReq(WebOperator operator) {
            return ModelService.UpsertReq.builder()
                    .model(Model.builder()
                            .id(id)
                            .credentialId(credentialId)
                            .code(code)
                            .name(name)
                            .type(type)
                            .defaultTemperature(defaultTemperature)
                            .defaultTopP(defaultTopP)
                            .maxContextTokens(maxContextTokens)
                            .weight(weight)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene(id == null ? "新增凭证模型" : "更新凭证模型")
                    .operator(operator)
                    .build();
        }
    }
}
