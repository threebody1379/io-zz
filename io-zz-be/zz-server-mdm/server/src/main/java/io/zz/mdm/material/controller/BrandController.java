package io.zz.mdm.material.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.material.entity.Brand;
import io.zz.mdm.material.service.BrandService;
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

/** 品牌主档接口；服务内路径 /brand/**，网关前缀 /mdm/**。 */
@RestController
@RequestMapping("/brand")
@RequiredArgsConstructor
public class BrandController {
    private final BrandService brandService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<BrandService.BrandDTO> page(@RequestBody BrandService.PageReq req) {
        return brandService.page(req);
    }

    @PostMapping("/list")
    public List<BrandService.BrandDTO> list(@RequestBody BrandService.ListReq req) {
        return brandService.list(req);
    }

    @PostMapping("/detail")
    public BrandService.BrandDTO detail(@RequestBody BrandService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return brandService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public BrandService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return brandService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String remark;
        EnableEnum status;
        /** 乐观锁版本号：更新必须回传列表/详情拿到的值 */
        Integer version;
        /** 需要显式置空的实体属性名，目前仅 ["remark"] */
        List<String> updateNullFields;

        public BrandService.UpsertReq toReq(WebOperator operator) {
            return BrandService.UpsertReq.builder()
                    .brand(Brand.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .remark(remark)
                            .status(status)
                            .version(version)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
