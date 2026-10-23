package io.zz.infra.xxx.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.xxx.entity.Xxx;
import io.zz.infra.xxx.entity.XxxItem;
import io.zz.infra.xxx.service.XxxService;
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
import java.util.Set;

@RestController
@RequestMapping("/xxx")
@RequiredArgsConstructor
public class XxxController {
    private final XxxService xxxService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(Xxx.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("features", features);
    }

    @PostMapping("/page")
    public IPage<XxxService.XxxDTO> page(@RequestBody XxxService.PageReq req) {
        return xxxService.page(req);
    }

    @PostMapping("/list")
    public List<XxxService.XxxDTO> list(@RequestBody XxxService.ListReq req) {
        return xxxService.list(req);
    }

    @PostMapping("/detail")
    public XxxService.XxxDTO detail(@RequestBody XxxService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return xxxService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public XxxService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return xxxService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody XxxService.StatReq req) {
        return xxxService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String sValue;
        Set<Xxx.Feature> enabledFeatures;
        Set<Xxx.Feature> disabledFeatures;
        List<XxxItem> items;

        public XxxService.UpsertReq toReq(WebOperator operator) {
            return XxxService.UpsertReq.builder()
                    .xxx(Xxx.builder()
                            .id(id)
                            .sValue(sValue)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .items(items)
                    .scene("更新Xxx")
                    .operator(operator)
                    .build();
        }
    }
}
