package io.zz.agent.model.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.model.entity.ModelVendor;
import io.zz.agent.model.service.ModelVendorService;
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
import java.util.stream.Collectors;

/**
 * 模型厂商。
 */
@RestController
@RequestMapping("/model/vendor")
@RequiredArgsConstructor
public class ModelVendorController {
    private final ModelVendorService vendorService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("protocolTypes", Arrays.stream(ModelVendor.ProtocolType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<ModelVendorService.VendorDTO> page(@RequestBody ModelVendorService.PageReq req) {
        return vendorService.page(req);
    }

    @PostMapping("/list")
    public List<ModelVendorService.VendorDTO> list(@RequestBody ModelVendorService.ListReq req) {
        return vendorService.list(req);
    }

    @PostMapping("/detail")
    public ModelVendorService.VendorDTO detail(@RequestBody ModelVendorService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return vendorService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ModelVendorService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return vendorService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        ModelVendor.ProtocolType protocolType;
        String baseUrl;
        String modelsPath;
        String chatPath;
        String embeddingPath;
        String website;
        String avatar;
        EnableEnum status;

        public ModelVendorService.UpsertReq toReq(WebOperator operator) {
            return ModelVendorService.UpsertReq.builder()
                    .vendor(ModelVendor.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .protocolType(protocolType)
                            .baseUrl(baseUrl)
                            .modelsPath(modelsPath)
                            .chatPath(chatPath)
                            .embeddingPath(embeddingPath)
                            .website(website)
                            .avatar(avatar)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增厂商" : "更新厂商")
                    .operator(operator)
                    .build();
        }
    }
}
