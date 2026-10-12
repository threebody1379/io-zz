package io.zz.support.excel.exportor;

import com.alibaba.excel.support.ExcelTypeEnum;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExportMetaTest {

    @Test
    void shouldReturnRawFilenameWhenFlagAbsent() {
        var meta = ExporterBuilder.ExportMeta.builder()
                .filename("用户列表.xlsx")
                .type(ExcelTypeEnum.XLSX)
                .build();
        assertEquals("用户列表.xlsx", meta.getFilename());
    }

    @Test
    void shouldAppendDateTimeAndXlsxSuffix() {
        var meta = ExporterBuilder.ExportMeta.builder()
                .filename("用户列表.xlsx")
                .type(ExcelTypeEnum.XLSX)
                .appendTimeToFilename(true)
                .build();
        String name = meta.getFilename();
        assertTrue(name.startsWith("用户列表_"), name);
        assertTrue(name.endsWith(".xlsx"), name);
        // 原扩展名应被剥离，不该出现 "用户列表.xlsx_..."
        assertTrue(!name.contains(".xlsx_"), name);
    }

    @Test
    void shouldAppendXlsSuffixForXlsType() {
        var meta = ExporterBuilder.ExportMeta.builder()
                .filename("报表.xls")
                .type(ExcelTypeEnum.XLS)
                .appendTimeToFilename(true)
                .build();
        String name = meta.getFilename();
        assertTrue(name.startsWith("报表_"), name);
        assertTrue(name.endsWith(".xls"), name);
        assertTrue(!name.contains(".xls_"), name);
    }

    @Test
    void shouldAppendDefaultXlsxSuffixWhenTypeNull() {
        var meta = ExporterBuilder.ExportMeta.builder()
                .filename("数据")
                .appendTimeToFilename(true)
                .build();
        assertTrue(meta.getFilename().endsWith(".xlsx"));
    }
}
