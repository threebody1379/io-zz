package io.zz.report.def.controller;

import io.zz.report.def.service.ReportDesignerService;
import io.zz.report.def.support.ColumnMeta;
import io.zz.report.def.support.TableMeta;
import io.zz.report.engine.SplResult;
import io.zz.support.common.json.JsonUtil;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 报表设计器接口：浏览数据源元数据、按 DSL 实时预览。
 * <p>
 * 与 /def/** 一致，网关 /report/** 前缀剥掉后即为本服务路径 /designer/**。
 */
@RestController
@RequestMapping("/designer")
@RequiredArgsConstructor
public class ReportDesignerController {

    private final ReportDesignerService reportDesignerService;

    /** 数据源下的表/视图 */
    @PostMapping("/tables")
    public List<TableMeta> tables(@RequestBody DataSourceReq req) {
        return reportDesignerService.tables(req.getDataSourceId());
    }

    /** 指定表的字段 */
    @PostMapping("/columns")
    public List<ColumnMeta> columns(@RequestBody ColumnsReq req) {
        return reportDesignerService.columns(req.getDataSourceId(), req.getTable());
    }

    /** 按当前 DSL 实时预览数据（只读，不落库） */
    @PostMapping("/preview")
    public SplResult preview(@RequestBody PreviewReq req) {
        return reportDesignerService.preview(req.toReq());
    }

    @Data
    static class DataSourceReq {
        Long dataSourceId;
    }

    @Data
    static class ColumnsReq {
        Long dataSourceId;
        String table;
    }

    @Data
    static class PreviewReq {
        Long dataSourceId;
        /** 查询 DSL：可直接传 JSON 对象，也可传已序列化的 JSON 字符串 */
        Object dsl;
        /** DSL 运行参数，未传值的参数条件预览时跳过 */
        Map<String, Object> params;
        /** 预览行数，默认 100，最大 500 */
        Integer limitSize;

        ReportDesignerService.PreviewReq toReq() {
            return ReportDesignerService.PreviewReq.builder()
                    .dataSourceId(dataSourceId)
                    .dsl(toDslJson(dsl))
                    .params(params)
                    .limitSize(limitSize)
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
