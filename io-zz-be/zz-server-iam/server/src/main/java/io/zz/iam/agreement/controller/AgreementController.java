package io.zz.iam.agreement.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.iam.agreement.entity.Agreement;
import io.zz.iam.agreement.service.AgreementService;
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
 * 用户协议Controller
 */
@RestController
@RequestMapping("/agreement")
@RequiredArgsConstructor
public class AgreementController {
    private final AgreementService agreementService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of(
                "scenes", Arrays.stream(Agreement.Scene.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "features", Arrays.stream(Agreement.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<AgreementService.AgreementDTO> page(@RequestBody AgreementService.PageReq req) {
        return agreementService.page(req);
    }

    @PostMapping("/list")
    public List<AgreementService.AgreementDTO> list(@RequestBody AgreementService.ListReq req) {
        return agreementService.list(req);
    }

    @PostMapping("/detail")
    public AgreementService.AgreementDTO detail(@RequestBody AgreementService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return agreementService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody AgreementService.StatReq req) {
        return agreementService.stat(req);
    }

    /**
     * 面向账户：当前生效协议，可按场景 / 应用过滤。允许匿名访问，匿名时只返回不要求登录的协议。
     */
    @IgnoreAuth
    @PostMapping("/published")
    public List<AgreementService.AgreementDTO> published(@RequestBody PublishedReq req, WebOperator operator) {
        return agreementService.published(req.toReq(operator));
    }

    @PostMapping("/upsert")
    public AgreementService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return agreementService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：toReq() 转成 Service 领域模型，操作人由框架注入而不是放在请求体里。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String content;
        String version;
        Agreement.Scene scene;
        Set<Long> appIds;
        EnableEnum status;
        Set<Agreement.Feature> enabledFeatures;
        Set<Agreement.Feature> disabledFeatures;

        public AgreementService.UpsertReq toReq(WebOperator operator) {
            return AgreementService.UpsertReq.builder()
                    .agreement(Agreement.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .content(content)
                            .version(version)
                            .scene(scene)
                            .appIds(appIds)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class PublishedReq {
        /**
         * 应用编码：按应用过滤协议；匿名访问时必填，还需用它解析租户
         */
        String appCode;
        String code;
        Agreement.Scene scene;

        public AgreementService.PublishedReq toReq(WebOperator operator) {
            return AgreementService.PublishedReq.builder()
                    .appCode(appCode)
                    .code(code)
                    .scene(scene)
                    .operator(operator)
                    .build();
        }
    }
}
