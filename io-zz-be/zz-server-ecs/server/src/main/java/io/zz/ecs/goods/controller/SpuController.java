package io.zz.ecs.goods.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.Spu;
import io.zz.ecs.goods.service.SpuService;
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

/**
 * 商品 SPU（标准产品单元）管理端接口。
 */
@RestController
@RequestMapping("/goods/spu")
@RequiredArgsConstructor
public class SpuController {
    private final SpuService spuService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<SpuService.SpuDTO> page(@RequestBody SpuService.PageReq req) {
        return spuService.page(req);
    }

    @PostMapping("/list")
    public List<SpuService.SpuDTO> list(@RequestBody SpuService.ListReq req) {
        return spuService.list(req);
    }

    @PostMapping("/detail")
    public SpuService.SpuDTO detail(@RequestBody SpuService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return spuService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody SpuService.StatReq req) {
        return spuService.stat(req);
    }

    @PostMapping("/upsert")
    public SpuService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return spuService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long categoryId;
        Long brandId;
        String image;
        String description;
        /** 图文详情（富文本 HTML，商品详情页展示） */
        String detail;
        Integer priority;
        EnableEnum status;
        /** 属性取值（SPU 维度，存于 goods_attr_ref；仅传 attrId/attrCode/attrName/attrValue） */
        List<AttrRef> attrs;
        /** 附件（直接归属该 SPU，存于 goods_attachment） */
        List<Attachment> attachments;

        public SpuService.UpsertReq toReq(WebOperator operator) {
            return SpuService.UpsertReq.builder()
                    .spu(Spu.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .categoryId(categoryId)
                            .brandId(brandId)
                            .image(image)
                            .description(description)
                            .detail(detail)
                            .priority(priority)
                            .status(status)
                            .build())
                    .attrs(attrs)
                    .attachments(attachments)
                    .scene("更新SPU")
                    .operator(operator)
                    .build();
        }
    }
}
