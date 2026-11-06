package io.zz.ecs.tms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.service.LogisticsSupplierService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.ConfigFieldUtils;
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

/**
 * 物流供应商（承运商）管理端接口。
 */
@RestController
@RequestMapping("/tms/supplier")
@RequiredArgsConstructor
public class LogisticsSupplierController {
    private final LogisticsSupplierService logisticsSupplierService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(LogisticsSupplier.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of(
                                "configClass", e.getConfigClass().getSimpleName(),
                                "providerClass", e.getProviderClass().getSimpleName(),
                                "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                        .build())
                .toList();
        // 已接入适配器的类型，前端据此区分「可对接承运商」与「仅手工维护」
        List<String> providerTypes = logisticsSupplierService.supportedProviderTypes().stream()
                .map(Enum::name)
                .sorted()
                .toList();
        return Map.of("statuses", statuses, "types", types, "providerTypes", providerTypes);
    }

    @PostMapping("/page")
    public IPage<LogisticsSupplierService.LogisticsSupplierDTO> page(
            @RequestBody LogisticsSupplierService.PageReq req) {
        return logisticsSupplierService.page(req);
    }

    @PostMapping("/list")
    public List<LogisticsSupplierService.LogisticsSupplierDTO> list(
            @RequestBody LogisticsSupplierService.ListReq req) {
        return logisticsSupplierService.list(req);
    }

    @PostMapping("/detail")
    public LogisticsSupplierService.LogisticsSupplierDTO detail(
            @RequestBody LogisticsSupplierService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return logisticsSupplierService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody LogisticsSupplierService.StatReq req) {
        return logisticsSupplierService.stat(req);
    }

    @PostMapping("/upsert")
    public LogisticsSupplierService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                                     WebOperator operator) {
        return logisticsSupplierService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * 编码创建后不可变，编辑时忽略传入值；创建时留空由系统生成。
     * ext 存承运商接入凭据（如顺丰 partnerId / checkWord / monthlyCard / endpoint）。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        LogisticsSupplier.Type type;
        String description;
        Integer priority;
        EnableEnum status;
        Map<String, Object> ext;
        /**
         * 需要显式置空的字段（Java 属性名，如 {@code description}）；不传表示不修改。
         */
        List<String> updateNullFields;

        public LogisticsSupplierService.UpsertReq toReq(WebOperator operator) {
            return LogisticsSupplierService.UpsertReq.builder()
                    .supplier(LogisticsSupplier.builder()
                            .id(id)
                            .code(code)
                            .type(type)
                            .description(description)
                            .priority(priority)
                            .status(status)
                            .ext(ext)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新物流供应商")
                    .operator(operator)
                    .build();
        }
    }
}
