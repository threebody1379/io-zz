package io.zz.report.def.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.report.def.entity.ReportDef;
import io.zz.report.def.service.ReportDefService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.json.JsonUtil;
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
 * 报表定义接口。网关 /report/** 与前端 /api/report/** 都会剥掉前缀，
 * 本服务内路径统一为 /def/**。
 */
@RestController
@RequestMapping("/def")
@RequiredArgsConstructor
public class ReportDefController {

    private final ReportDefService reportDefService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<ReportDefService.ReportDefDTO> page(@RequestBody ReportDefService.PageReq req) {
        return reportDefService.page(req);
    }

    @PostMapping("/list")
    public List<ReportDefService.ReportDefDTO> list(@RequestBody ReportDefService.ListReq req) {
        return reportDefService.list(req);
    }

    @PostMapping("/detail")
    public ReportDefService.ReportDefDTO detail(@RequestBody ReportDefService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return reportDefService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ReportDefService.StatReq req) {
        return reportDefService.stat(req);
    }

    @PostMapping("/upsert")
    public ReportDefService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return reportDefService.upsert(req.toReq(operator));
    }

    /**
     * 执行报表：只读，不落库、不发事件，因此不声明 WebOperator。
     */
    @PostMapping("/execute")
    public ReportDefService.ReportResult execute(@RequestBody ReportDefService.ExecuteReq req) {
        return reportDefService.execute(req);
    }

    /**
     * 异步导出列表报表：入参与 {@code /execute} 一致（但不受表格 100 行的预览限制），
     * 立即返回 DTS 任务 id，前端提示用户到下载中心查看进度与下载。
     */
    @PostMapping("/export/async")
    public Map<String, Long> exportAsync(@RequestBody ReportDefService.ExecuteReq req) {
        return Map.of("taskId", reportDefService.exportAsync(req));
    }

    /**
     * HTTP 层请求体：toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        /** 报表分类ID（report_category.id，不传由分类管理端维护） */
        Long categoryId;
        ReportDef.ReportMode mode;
        /**
         * 主数据集ID（report_dataset.id）：报表不再自带 DSL，查询一律由数据集提供；
         * 列表报表必填，大屏报表可空（数据来自画布组件各自引用的数据集）
         */
        Long datasetId;
        /** 展示配置：可直接传 JSON 对象，也可传已序列化的 JSON 字符串 */
        Object viewConfig;
        String description;
        EnableEnum status;
        Integer priority;
        List<String> updateNullFields;

        public ReportDefService.UpsertReq toReq(WebOperator operator) {
            return ReportDefService.UpsertReq.builder()
                    .reportDef(ReportDef.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .categoryId(categoryId)
                            .mode(mode)
                            .datasetId(datasetId)
                            .viewConfig(toJson(viewConfig))
                            .description(description)
                            .status(status)
                            .priority(priority)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("维护报表定义")
                    .operator(operator)
                    .build();
        }

        private String toJson(Object value) {
            if (value == null) {
                return null;
            }
            return value instanceof String string ? string : JsonUtil.toJsonString(value);
        }
    }
}
