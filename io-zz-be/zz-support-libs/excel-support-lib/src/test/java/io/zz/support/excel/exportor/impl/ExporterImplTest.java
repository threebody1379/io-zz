package io.zz.support.excel.exportor.impl;

import io.zz.support.common.web.resp.PageResp;
import io.zz.support.excel.exportor.ExportSheetMeta;
import io.zz.support.excel.exportor.ExportSheetMeta.Header;
import io.zz.support.excel.exportor.ExportSheetMeta.MultiHeader;
import io.zz.support.excel.exportor.ExportSheetMeta.ValueType;
import io.zz.support.excel.exportor.ExporterBuilder.ExportMeta;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExporterImplTest {

    private static final DataFormatter FORMATTER = new DataFormatter();

    @Test
    void shouldExportSingleHeaderWithJsonPointerAndValueType() throws IOException {
        List<Object> rows = List.of(
                Map.of(
                        "name", "张三",
                        "amount", new BigDecimal("1234.5"),
                        "ratio", new BigDecimal("0.1234"),
                        "createTime", "2026-09-17 10:30:00",
                        "enabled", true),
                Map.of("name", "李四"));

        ExportSheetMeta sheet = ExportSheetMeta.builder()
                .sheetName("明细")
                .headers(List.of(
                        Header.of("姓名", "/name"),
                        Header.builder().name("金额").jsonPointer("/amount").valueType(ValueType.BIG_DECIMAL).build(),
                        Header.builder().name("比例").jsonPointer("/ratio").valueType(ValueType.PERCENT).build(),
                        Header.builder().name("创建时间").jsonPointer("/createTime").valueType(ValueType.DATE_TIME).build(),
                        Header.builder().name("启用").jsonPointer("/enabled").valueType(ValueType.BOOLEAN).build()))
                .listValueSupplier(() -> rows)
                .build();

        try (Workbook wb = read(export(sheet))) {
            Sheet s = wb.getSheet("明细");
            assertEquals(List.of("姓名", "金额", "比例", "创建时间", "启用"), texts(s.getRow(0), 5));

            Row r1 = s.getRow(1);
            assertEquals("张三", text(r1.getCell(0)));
            assertEquals("1,234.50", text(r1.getCell(1)));
            assertEquals("12.34%", text(r1.getCell(2)));
            assertEquals("2026-09-17 10:30:00", text(r1.getCell(3)));
            assertEquals("TRUE", text(r1.getCell(4)));

            // 缺失字段 -> 空单元格
            Row r2 = s.getRow(2);
            assertEquals("李四", text(r2.getCell(0)));
            assertEquals("", text(r2.getCell(1)));
            assertEquals("", text(r2.getCell(2)));
        }
    }

    @Test
    void shouldExportMultiHeader() throws IOException {
        ExportSheetMeta sheet = ExportSheetMeta.builder()
                .sheetName("多级")
                .multiHeaders(List.of(
                        MultiHeader.builder()
                                .header(Header.of("用户", "/user"))
                                .children(List.of(
                                        Header.of("姓名", "/name"),
                                        Header.builder().name("年龄").jsonPointer("/age")
                                                .valueType(ValueType.INTEGER).build()))
                                .build(),
                        MultiHeader.builder()
                                .header(Header.of("备注", "/remark"))
                                .children(List.of())
                                .build()))
                .listValueSupplier(() -> List.of(Map.of("name", "张三", "age", 30, "remark", "VIP")))
                .build();

        try (Workbook wb = read(export(sheet))) {
            Sheet s = wb.getSheet("多级");
            // 一级表头：有子节点的跨列合并，无子节点的单独占一列
            assertEquals(List.of("用户", "用户", "备注"), texts(s.getRow(0), 3));
            // 二级表头
            assertEquals("姓名", text(s.getRow(1).getCell(0)));
            assertEquals("年龄", text(s.getRow(1).getCell(1)));

            // 数据行从第三行开始
            Row data = s.getRow(2);
            assertEquals("张三", text(data.getCell(0)));
            assertEquals("30", text(data.getCell(1)));
            assertEquals("VIP", text(data.getCell(2)));
        }
    }

    @Test
    void shouldTruncateAndAppendMessageWhenExceedLimit() throws IOException {
        List<Object> rows = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            rows.add(Map.of("name", "n" + i));
        }
        ExportSheetMeta sheet = ExportSheetMeta.builder()
                .sheetName("截断")
                .headers(List.of(Header.of("姓名", "/name")))
                .listValueSupplier(() -> rows)
                .limit(3)
                .build();

        try (Workbook wb = read(export(sheet))) {
            Sheet s = wb.getSheet("截断");
            // 1 行表头 + 3 行数据 + 1 行提示
            assertEquals(5, s.getLastRowNum() + 1);
            assertEquals("n1", text(s.getRow(1).getCell(0)));
            assertEquals("n3", text(s.getRow(3).getCell(0)));
            assertEquals("导出条数超过限制[3]", text(s.getRow(4).getCell(0)));
        }
    }

    @Test
    void shouldPageThroughAllData() throws IOException {
        List<Object> all = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            all.add(Map.of("name", "n" + i));
        }
        int pageSize = 2;
        ExportSheetMeta sheet = ExportSheetMeta.builder()
                .sheetName("分页")
                .headers(List.of(Header.of("姓名", "/name")))
                .pageValueSupplier(page -> {
                    int from = (page - 1) * pageSize;
                    List<Object> slice = from >= all.size()
                            ? List.of()
                            : all.subList(from, Math.min(from + pageSize, all.size()));
                    return PageResp.builder()
                            .total(all.size())
                            .size(pageSize)
                            .current(page)
                            .data(slice)
                            .build();
                })
                .build();

        try (Workbook wb = read(export(sheet))) {
            Sheet s = wb.getSheet("分页");
            assertEquals(1 + 5, s.getLastRowNum() + 1);
            assertEquals("n1", text(s.getRow(1).getCell(0)));
            assertEquals("n5", text(s.getRow(5).getCell(0)));
        }
    }

    @Test
    void shouldExportHeaderOnlyWhenNoData() throws IOException {
        ExportSheetMeta sheet = ExportSheetMeta.builder()
                .sheetName("空")
                .headers(List.of(Header.of("姓名", "/name")))
                .listValueSupplier(List::of)
                .build();

        try (Workbook wb = read(export(sheet))) {
            Sheet s = wb.getSheet("空");
            // 无数据也要生成 sheet 与表头
            assertEquals("姓名", text(s.getRow(0).getCell(0)));
            assertTrue(s.getLastRowNum() <= 1);
        }
    }

    @Test
    void shouldExportRemainingValueTypes() throws IOException {
        Map<String, Object> row = Map.of(
                "count", 1234567,
                "total", 9876543210L,
                "price", new BigDecimal("1234.5"),
                "day", "2026-09-17",
                "clock", "10:30:00");

        ExportSheetMeta sheet = ExportSheetMeta.builder()
                .sheetName("类型")
                .headers(List.of(
                        Header.builder().name("数量").jsonPointer("/count").valueType(ValueType.INTEGER).build(),
                        Header.builder().name("总量").jsonPointer("/total").valueType(ValueType.LONG).build(),
                        Header.builder().name("价格").jsonPointer("/price").valueType(ValueType.CURRENCY).build(),
                        Header.builder().name("日期").jsonPointer("/day").valueType(ValueType.DATE).build(),
                        Header.builder().name("时间").jsonPointer("/clock").valueType(ValueType.TIME).build()))
                .listValueSupplier(() -> List.of(row))
                .build();

        try (Workbook wb = read(export(sheet))) {
            Row r = wb.getSheet("类型").getRow(1);
            assertEquals("1,234,567", text(r.getCell(0)));
            assertEquals("9,876,543,210", text(r.getCell(1)));
            assertEquals("¥1,234.50", text(r.getCell(2)));
            assertEquals("2026-09-17", text(r.getCell(3)));
            assertEquals("10:30:00", text(r.getCell(4)));
        }
    }

    @Test
    void shouldExportNestedObjectAndArrayByJsonPointer() throws IOException {
        // 嵌套对象 + 数组下标定位（POJO 形式的数据源）
        Order order = new Order("SO-001",
                new Customer("张三", new Contact("13800000000")),
                List.of(new Item(new BigDecimal("11.11")), new Item(new BigDecimal("22.22"))));

        ExportSheetMeta sheet = ExportSheetMeta.builder()
                .sheetName("嵌套")
                .headers(List.of(
                        Header.of("订单号", "/orderNo"),
                        Header.of("客户名", "/customer/name"),
                        Header.of("客户电话", "/customer/contact/phone"),
                        Header.builder().name("首项金额").jsonPointer("/items/0/amount")
                                .valueType(ValueType.BIG_DECIMAL).build(),
                        Header.builder().name("次项金额").jsonPointer("/items/1/amount")
                                .valueType(ValueType.BIG_DECIMAL).build()))
                .listValueSupplier(() -> List.of(order))
                .build();

        try (Workbook wb = read(export(sheet))) {
            Row r = wb.getSheet("嵌套").getRow(1);
            assertEquals("SO-001", text(r.getCell(0)));
            assertEquals("张三", text(r.getCell(1)));
            assertEquals("13800000000", text(r.getCell(2)));
            assertEquals("11.11", text(r.getCell(3)));
            assertEquals("22.22", text(r.getCell(4)));
        }
    }

    record Item(BigDecimal amount) {
    }

    record Contact(String phone) {
    }

    record Customer(String name, Contact contact) {
    }

    record Order(String orderNo, Customer customer, List<Item> items) {
    }

    private static byte[] export(ExportSheetMeta... sheets) {
        ExportMeta meta = ExportMeta.builder()
                .scene("test")
                .filename("test.xlsx")
                .metas(List.of(sheets))
                .build();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ExporterImpl(meta, null, null, Runnable::run).exportSync(out);
        return out.toByteArray();
    }

    private static Workbook read(byte[] bytes) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private static List<String> texts(Row row, int count) {
        List<String> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            values.add(text(row.getCell(i)));
        }
        return values;
    }

    /** 用 DataFormatter 取单元格的“显示值”，可直观看到数字/日期格式是否生效。 */
    private static String text(Cell cell) {
        return cell == null ? "" : FORMATTER.formatCellValue(cell);
    }
}
