package io.zz.mdm.region.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.region.domain.Region;
import io.zz.mdm.region.service.RegionService;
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

/**
 * 行政区划管理端接口。按租户隔离（md_region.tenant_id），租户可在自己的区划树下添加镇/街道。
 * <p>
 * geoHash 不对外接收，由服务端根据经纬度（lng/lat）自动计算；code 创建后不可修改。
 */
@RestController
@RequestMapping("/region")
@RequiredArgsConstructor
public class RegionController {
    private final RegionService regionService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> levels = Arrays.stream(Region.RegionTypeEnum.values())
                .filter(e -> e != Region.RegionTypeEnum.UNKNOWN)
                .map(e -> WebOption.builder()
                        .code(e.getLevel())
                        .name(e.name())
                        .build())
                .toList();
        return Map.of("status", status, "levels", levels);
    }

    @PostMapping("/page")
    public IPage<RegionService.RegionDTO> page(@RequestBody RegionService.PageReq req) {
        return regionService.page(req);
    }

    @PostMapping("/list")
    public List<RegionService.RegionDTO> list(@RequestBody RegionService.ListReq req) {
        return regionService.list(req);
    }

    @PostMapping("/detail")
    public RegionService.RegionDTO detail(@RequestBody RegionService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return regionService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody RegionService.StatReq req) {
        return regionService.stat(req);
    }

    @PostMapping("/tree")
    public List<RegionService.RegionTreeNodeDTO> tree(@RequestBody RegionService.TreeReq req) {
        return regionService.tree(req);
    }

    @PostMapping("/upsert")
    public RegionService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return regionService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long parentId;
        Short level;
        BigDecimal lng;
        BigDecimal lat;
        EnableEnum status;

        public RegionService.UpsertReq toReq(WebOperator operator) {
            return RegionService.UpsertReq.builder()
                    .region(Region.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .parentId(parentId)
                            .level(level)
                            .lng(lng)
                            .lat(lat)
                            .status(status)
                            .build())
                    .scene("维护行政区划")
                    .operator(operator)
                    .build();
        }
    }
}
