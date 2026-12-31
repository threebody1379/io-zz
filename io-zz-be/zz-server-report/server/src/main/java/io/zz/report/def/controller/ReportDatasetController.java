package io.zz.report.def.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.report.def.entity.ReportDataset;
import io.zz.report.def.service.ReportDatasetService;
import io.zz.report.engine.SplResult;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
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
 * 报表数据集接口。网关 /report/** 与前端 /api/report/** 都会剥掉前缀，
 * 本服务内路径统一为 /dataset/**。
 */
@RestController
@RequestMapping("/dataset")
@RequiredArgsConstructor
public class ReportDatasetController {

    private final ReportDatasetService reportDatasetService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<ReportDatasetService.ReportDatasetDTO> page(@RequestBody ReportDatasetService.PageReq req) {
        return reportDatasetService.page(req);
    }

    @PostMapping("/list")
    public List<ReportDatasetService.ReportDatasetDTO> list(@RequestBody ReportDatasetService.ListReq req) {
        return reportDatasetService.list(req);
    }

    @PostMapping("/detail")
    public ReportDatasetService.ReportDatasetDTO detail(@RequestBody ReportDatasetService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return reportDatasetService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ReportDatasetService.StatReq req) {
        return reportDatasetService.stat(req);
    }

    @PostMapping("/upsert")
    public ReportDatasetService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return reportDatasetService.upsert(req.toReq(operator));
    }

    /**
     * 执行数据集：只读，不落库、不发事件，因此不声明 WebOperator。
     */
    @PostMapping("/execute")
    public SplResult execute(@RequestBody ReportDatasetService.ExecuteReq req) {
        return reportDatasetService.execute(req);
    }

    /**
     * HTTP 层请求体：toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        /** 数据集分类ID（report_category.id） */
        Long categoryId;
        /** 数据源编码（report_datasource.code） */
        String dataSource;
        /** 统一查询 DSL：可直接传 JSON 对象，也可传已序列化的 JSON 字符串 */
        Object dsl;
        String spl;
        String paramDef;
        String description;
        EnableEnum status;
        Integer priority;
        List<String> updateNullFields;

        public ReportDatasetService.UpsertReq toReq(WebOperator operator) {
            return ReportDatasetService.UpsertReq.builder()
                    .dataset(ReportDataset.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .categoryId(categoryId)
                            .dataSource(dataSource)
                            .dsl(toDslJson(dsl))
                            .spl(spl)
                            .paramDef(paramDef)
                            .description(description)
                            .status(status)
                            .priority(priority)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("维护报表数据集")
                    .operator(operator)
                    .build();
        }

        private String toDslJson(Object value) {
            if (value == null) {
                return null;
            }
            return value instanceof String string ? string : JsonUtil.toJsonString(value);
        }
    }
}
