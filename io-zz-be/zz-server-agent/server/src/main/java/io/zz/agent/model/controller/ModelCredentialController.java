package io.zz.agent.model.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.model.entity.ModelVendor;
import io.zz.agent.model.entity.ModelCredential;
import io.zz.agent.model.service.ModelCredentialService;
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
 * 大模型凭证。
 */
@RestController
@RequestMapping("/model/credential")
@RequiredArgsConstructor
public class ModelCredentialController {
    private final ModelCredentialService credentialService;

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
    public IPage<ModelCredentialService.ModelCredentialDTO> page(@RequestBody ModelCredentialService.PageReq req) {
        return credentialService.page(req);
    }

    @PostMapping("/list")
    public List<ModelCredentialService.ModelCredentialDTO> list(@RequestBody ModelCredentialService.ListReq req) {
        return credentialService.list(req);
    }

    @PostMapping("/detail")
    public ModelCredentialService.ModelCredentialDTO detail(@RequestBody ModelCredentialService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedModels(true);
        return credentialService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ModelCredentialService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return credentialService.upsert(req.toReq(operator));
    }

    /**
     * 查询厂商侧当前可用的模型列表（OpenAI 兼容 / Anthropic 协议）。
     */
    @PostMapping("/remote/models")
    public List<ModelCredentialService.RemoteModel> remoteModels(@RequestBody RemoteModelsReq req) {
        return credentialService.remoteModels(req.toReq());
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String name;
        Long vendorId;
        String apiKey;
        String remark;
        EnableEnum status;

        public ModelCredentialService.UpsertReq toReq(WebOperator operator) {
            return ModelCredentialService.UpsertReq.builder()
                    .credential(ModelCredential.builder()
                            .id(id)
                            .name(name)
                            .vendorId(vendorId)
                            .apiKey(apiKey)
                            .remark(remark)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增凭证" : "更新凭证")
                    .operator(operator)
                    .build();
        }
    }

    /**
     * 查询远程模型列表的请求体。
     */
    @Data
    static class RemoteModelsReq {
        Long credentialId;

        public ModelCredentialService.RemoteModelsReq toReq() {
            return ModelCredentialService.RemoteModelsReq.builder()
                    .credentialId(credentialId)
                    .build();
        }
    }
}
