package io.zz.report.def.service.impl;

import io.zz.report.engine.SplResult;
import io.zz.support.excel.exportor.ExportSheetMeta;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 报表导出的表头映射：显示名优先级、JSON Pointer 转义、列值类型与 Sheet 名清洗。
 */
class ReportDefExportHeadersTest {

    @Test
    void exportHeadersPrefersViewConfigLabel() {
        String viewConfig = """
                {"columns":[{"field":"AMOUNT","label":"金额"}]}
                """;
        List<SplResult.ColumnMeta> columns = List.of(
                new SplResult.ColumnMeta("amount", "amount", "DECIMAL"),
                new SplResult.ColumnMeta("remark", "订单备注", "VARCHAR"),
                new SplResult.ColumnMeta("order_no", "order_no", "VARCHAR"));

        List<ExportSheetMeta.Header> headers = ReportDefServiceImpl.exportHeaders(viewConfig, columns);

        // 展示配置（大小写不敏感）优先，其次结果集列标签，最后列名
        assertEquals("金额", headers.get(0).getName());
        assertEquals("订单备注", headers.get(1).getName());
        assertEquals("order_no", headers.get(2).getName());
        assertEquals("/amount", headers.get(0).getJsonPointer());
        assertEquals(ExportSheetMeta.ValueType.BIG_DECIMAL, headers.get(0).getValueType());
        assertEquals(ExportSheetMeta.ValueType.STRING, headers.get(2).getValueType());
    }

    @Test
    void exportHeadersEscapesJsonPointer() {
        List<SplResult.ColumnMeta> columns = List.of(
                new SplResult.ColumnMeta("a/b", "a/b", "VARCHAR"),
                new SplResult.ColumnMeta("c~d", "c~d", "VARCHAR"));

        List<ExportSheetMeta.Header> headers = ReportDefServiceImpl.exportHeaders(null, columns);

        assertEquals("/a~1b", headers.get(0).getJsonPointer());
        assertEquals("/c~0d", headers.get(1).getJsonPointer());
    }

    @Test
    void exportHeadersFallsBackWhenViewConfigIsBroken() {
        List<ExportSheetMeta.Header> headers = ReportDefServiceImpl.exportHeaders("not-json",
                List.of(new SplResult.ColumnMeta("amount", "金额", "DECIMAL")));

        assertEquals("金额", headers.get(0).getName());
    }

    @Test
    void valueTypeOfMapsJdbcTypes() {
        assertEquals(ExportSheetMeta.ValueType.LONG, ReportDefServiceImpl.valueTypeOf("BIGINT"));
        assertEquals(ExportSheetMeta.ValueType.INTEGER, ReportDefServiceImpl.valueTypeOf("INT"));
        assertEquals(ExportSheetMeta.ValueType.INTEGER, ReportDefServiceImpl.valueTypeOf("SMALLINT"));
        assertEquals(ExportSheetMeta.ValueType.BIG_DECIMAL, ReportDefServiceImpl.valueTypeOf("DECIMAL"));
        assertEquals(ExportSheetMeta.ValueType.BIG_DECIMAL, ReportDefServiceImpl.valueTypeOf("DOUBLE"));
        // 时间列在结果集里已是 ISO 字符串，按文本导出，不做二次解析
        assertEquals(ExportSheetMeta.ValueType.STRING, ReportDefServiceImpl.valueTypeOf("TIMESTAMP"));
        assertEquals(ExportSheetMeta.ValueType.STRING, ReportDefServiceImpl.valueTypeOf(null));
    }

    @Test
    void sheetNameIsSanitizedAndTruncated() {
        assertEquals("销售_统计", ReportDefServiceImpl.sheetName("销售/统计"));
        assertEquals("报表数据", ReportDefServiceImpl.sheetName(""));

        String longName = "名".repeat(40);
        assertEquals(31, ReportDefServiceImpl.sheetName(longName).length());
    }
}
