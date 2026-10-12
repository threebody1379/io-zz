package io.zz.infra.dict.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.dict.entity.Dict;
import io.zz.infra.dict.service.DictService;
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
@RequestMapping("/dict")
@RequiredArgsConstructor
public class DictController {
    private final DictService dictService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(Dict.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("status", status, "types", types);
    }

    @PostMapping("/page")
    public IPage<DictService.DictDTO> page(@RequestBody DictService.PageReq req) {
        return dictService.page(req);
    }

    @PostMapping("/list")
    public List<DictService.DictDTO> list(@RequestBody DictService.ListReq req) {
        return dictService.list(req);
    }

    @PostMapping("/detail")
    public DictService.DictDTO detail(@RequestBody DictService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return dictService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public DictService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return dictService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Dict.Type type;
        EnableEnum status;
        String remark;

        public DictService.UpsertReq toReq(WebOperator operator) {
            return DictService.UpsertReq.builder()
                    .dict(Dict.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .status(status)
                            .remark(remark)
                            .build())
                    .scene("更新数据字典")
                    .operator(operator)
                    .build();
        }
    }
}
