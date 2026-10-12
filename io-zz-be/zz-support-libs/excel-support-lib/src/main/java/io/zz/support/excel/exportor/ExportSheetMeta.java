package io.zz.support.excel.exportor;

import com.google.common.base.Strings;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.req.PageReq;
import io.zz.support.common.web.resp.PageResp;
import lombok.*;
import org.apache.commons.collections4.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public
class ExportSheetMeta {
    String sheetName;

    /**
     * 单层表头，与 multiHeaders 二选一
     */
    @Getter(AccessLevel.NONE)
    List<Header> headers;

    /**
     * 两层表头，与 headers 二选一
     */
    List<MultiHeader> multiHeaders;

    /**
     * 分页取数，与 listValueSupplier 二选一
     */
    Function<Integer, PageResp<Object>> pageValueSupplier;

    /**
     * 一次性取数，与 pageValueSupplier 二选一
     */
    Supplier<List<Object>> listValueSupplier;

    /**
     * 限制条数
     */
    Integer limit;

    public void check() {
        Zssert.checkStringNotEmpty(sheetName, "SheetName不能为空");
        //headers multiHeaders 只能有一个
        Zssert.isTrue((headers == null) ^ (multiHeaders == null),
                "Sheet[" + sheetName + "]的headers与multiHeaders必须配置且只能配置一个");
        //pageValueSupplier listValueSupplier只能有一个
        Zssert.isTrue((pageValueSupplier == null) ^ (listValueSupplier == null),
                "Sheet[" + sheetName + "]的pageValueSupplier与listValueSupplier必须配置且只能配置一个");

    }

    /**
     * 将 headers / multiHeaders 打平
     * 每个元素是一列，列内按层级由浅到深排列，缺层级的列由 EasyExcel 自动纵向下沉合并。
     */
    public List<List<Header>> getFlatHeaders() {
        if (headers != null) {
            // 单层表头：每列只有一个层级
            return headers.stream()
                    .map(List::of)
                    .collect(java.util.stream.Collectors.toList());
        }
        // 两层表头：每个二级表头与其一级表头组成一列；无子节点的只保留一级表头
        List<List<Header>> flat = new java.util.ArrayList<>();
        for (MultiHeader multiHeader : multiHeaders) {
            if (CollectionUtils.isEmpty(multiHeader.getChildren())) {
                flat.add(List.of(multiHeader.getHeader()));
                continue;
            }
            for (Header child : multiHeader.getChildren()) {
                flat.add(List.of(multiHeader.getHeader(), child));
            }
        }
        return flat;
    }

    public Function<Integer, PageResp<Object>> getValueSupplier() {
        if (pageValueSupplier != null) {
            return pageValueSupplier;
        }
        return integer -> {
            List<Object> data = listValueSupplier.get();
            return PageResp.builder()
                    .total(data.size())
                    .current(PageReq.DEFAULT_PAGE_NUMBER)
                    .size(Integer.MAX_VALUE)
                    .data(data)
                    .build();
        };
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MultiHeader {
        Header header;
        List<Header> children;

        void check() {
            Zssert.checkNonNull(header, "header不能为空");
            Zssert.checkStringNotEmpty(header.getName(), "表头名称不能为空");
            if (CollectionUtils.isEmpty(children)) {
                Zssert.isTrue(!Strings.isNullOrEmpty(header.getJsonPointer()), "表头jsonPointer不能为空");
            } else {
                Zssert.isTrue(Strings.isNullOrEmpty(header.getJsonPointer()), "一级表头jsonPointer不生效");
            }
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    public static class Header {
        String name;
        String jsonPointer;
        ValueType valueType;
        String formatter;

        @Builder
        public Header(String name, String jsonPointer, ValueType valueType, String formatter) {
            Zssert.checkStringNotEmpty(name, "表头不能为空");
            Zssert.checkStringNotEmpty(jsonPointer, "json定位不能为空");
            this.name = name;
            this.jsonPointer = jsonPointer;
            this.valueType = Optional.ofNullable(valueType).orElse(ValueType.STRING);
            this.formatter = Optional.ofNullable(formatter).orElse(this.valueType.formatter);
        }

        public static Header of(String name, String jsonPointer) {
            return new Header(name, jsonPointer, ValueType.STRING, null);
        }
    }

    /**
     * 列值类型：决定按 jsonPointer 取到的 JSON 值转换成哪种 Java 类型，
     * 以及单元格显示格式（formatter，为空表示不做数字/日期格式化）。
     */
    @Getter
    @AllArgsConstructor
    public enum ValueType {
        /** 文本 */
        STRING(""),
        /** 整数（Integer） */
        INTEGER("#,##0"),
        /** 长整数（Long） */
        LONG("#,##0"),
        /** 小数（BigDecimal） */
        BIG_DECIMAL("#,##0.00"),
        /** 百分比（BigDecimal，取值为小数，如 0.1234 显示 12.34%） */
        PERCENT("0.00%"),
        /** 金额（BigDecimal） */
        CURRENCY("¥#,##0.00"),
        /** 日期（LocalDate） */
        DATE("yyyy-MM-dd"),
        /** 日期时间（LocalDateTime） */
        DATE_TIME("yyyy-MM-dd HH:mm:ss"),
        /** 时间（LocalTime） */
        TIME("HH:mm:ss"),
        /** 布尔（Boolean） */
        BOOLEAN("");

        private final String formatter;
    }
}
