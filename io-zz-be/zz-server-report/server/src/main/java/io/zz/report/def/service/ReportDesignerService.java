package io.zz.report.def.service;

import io.zz.report.def.support.ColumnMeta;
import io.zz.report.def.support.TableMeta;
import io.zz.report.engine.SplResult;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 报表设计器：数据源元数据浏览 + DSL 实时预览。
 * <p>
 * 设计器只产出 report_def.dsl，保存仍走 {@code /def/upsert}，保证与报表执行同一套校验。
 */
public interface ReportDesignerService {

    /** 数据源下的表/视图列表，供设计器选表 */
    List<TableMeta> tables(Long dataSourceId);

    /** 指定表的字段列表，供设计器选字段、配过滤条件 */
    List<ColumnMeta> columns(Long dataSourceId, String table);

    /** 按当前 DSL 实时预览数据（不落库） */
    SplResult preview(PreviewReq previewReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PreviewReq {
        Long dataSourceId;
        /** 查询 DSL JSON（表/字段/条件/分组/排序） */
        String dsl;
        /** DSL 运行参数；未传值的参数条件在预览时跳过 */
        Map<String, Object> params;
        /** 预览行数，默认 100，最大 500 */
        Integer limitSize;
    }
}
