package io.zz.support.excel.exportor.impl;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.support.ExcelTypeEnum;
import com.alibaba.excel.write.handler.CellWriteHandler;
import com.alibaba.excel.write.handler.context.CellWriteHandlerContext;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.google.common.collect.ImmutableMap;
import io.zz.support.common.cloud.DtsTaskClient;
import io.zz.support.common.cloud.OssClient;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.req.PageReq;
import io.zz.support.common.web.resp.PageResp;
import io.zz.support.excel.exportor.ExportSheetMeta;
import io.zz.support.excel.exportor.Exporter;
import io.zz.support.excel.exportor.ExporterBuilder;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Workbook;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;

@Slf4j
public class ExporterImpl implements Exporter {

    private final ExporterBuilder.ExportMeta exportMeta;
    private final OssClient ossClient;
    private final DtsTaskClient dtsClient;
    private final Executor executor;

    // 要删除的符号列表
    private static final String[] DECIMAL_SEARCH = {",", "%", "¥", "$"};
    // 全部替换为空字符串
    private static final String[] DECIMAL_REPLATE = {"", "", "", ""};

    /**
     * 取值函数表：key 为列值类型，value 为 (JSON 节点, 该列 formatter) -> 单元格值。
     * <p>
     * 初始化时校验覆盖所有 {@link ExportSheetMeta.ValueType}，避免新增类型后漏配函数导致运行时 NPE。
     */
    private static final Map<ExportSheetMeta.ValueType, BiFunction<JsonNode, String, Object>> VALUE_EXTRACTORS = ImmutableMap
            .<ExportSheetMeta.ValueType, BiFunction<JsonNode, String, Object>>builder()
            .put(ExportSheetMeta.ValueType.STRING,
                    (node, formatter) -> node.isValueNode() ? node.asString() : node.toString())
            .put(ExportSheetMeta.ValueType.INTEGER, (node, formatter) -> {
                if (node.isNumber()) {
                    return node.intValue();
                }
                String value = StringUtils.strip(StringUtils.replaceEach(text(node), DECIMAL_SEARCH, DECIMAL_REPLATE));
                return value.isEmpty() ? null : Integer.parseInt(value);
            })
            .put(ExportSheetMeta.ValueType.LONG, (node, formatter) -> {
                if (node.isNumber()) {
                    return node.longValue();
                }
                String value = StringUtils.strip(StringUtils.replaceEach(text(node), DECIMAL_SEARCH, DECIMAL_REPLATE));
                return value.isEmpty() ? null : Long.parseLong(value);
            })
            .put(ExportSheetMeta.ValueType.BIG_DECIMAL, (node, formatter) -> toBigDecimal(node))
            .put(ExportSheetMeta.ValueType.PERCENT, (node, formatter) -> toBigDecimal(node))
            .put(ExportSheetMeta.ValueType.CURRENCY, (node, formatter) -> toBigDecimal(node))
            .put(ExportSheetMeta.ValueType.DATE, (node, formatter) -> {
                if (node.isNumber()) {
                    return toLocalDateTime(node, formatter).toLocalDate();
                }
                String value = text(node);
                try {
                    return LocalDate.parse(value);
                } catch (DateTimeParseException ignored) {
                    return LocalDate.parse(value, DateTimeFormatter.ofPattern(formatter));
                }
            })
            .put(ExportSheetMeta.ValueType.DATE_TIME, (node, formatter) -> toLocalDateTime(node, formatter))
            .put(ExportSheetMeta.ValueType.TIME, (node, formatter) -> {
                LocalTime value;
                if (node.isNumber()) {
                    value = toLocalDateTime(node, formatter).toLocalTime();
                } else {
                    String v = text(node);
                    try {
                        value = LocalTime.parse(v);
                    } catch (DateTimeParseException ignored) {
                        value = LocalTime.parse(v, DateTimeFormatter.ofPattern(formatter));
                    }
                }
                return value.format(DateTimeFormatter.ofPattern(formatter));
            })
            .put(ExportSheetMeta.ValueType.BOOLEAN, (node, formatter) -> {
                if (node.isBoolean()) {
                    return node.asBoolean();
                }
                String value = text(node);
                if (value.isEmpty()) {
                    return null;
                }
                return "1".equals(value) || "是".equals(value)
                        || "Y".equalsIgnoreCase(value) || Boolean.parseBoolean(value);
            })
            .build();

    @Builder
    public ExporterImpl(ExporterBuilder.ExportMeta exportMeta,
                        OssClient ossClient,
                        DtsTaskClient dtsClient,
                        Executor executor) {
        this.exportMeta = exportMeta;
        this.ossClient = ossClient;
        this.dtsClient = dtsClient;
        this.executor = executor;
    }

    @Override
    public Long exportAsync() {
        Zssert.checkNonNull(ossClient, "OssClient 未配置，无法异步导出");
        Zssert.checkNonNull(dtsClient, "DtsTaskClient 未配置，无法异步导出");
        // 提交前先解析最终文件名（含时间/后缀），保证 DTS 任务名与实际上传文件名一致
        String filename = exportMeta.getFilename();
        // 1. 先向 DTS 提交一个导出任务，拿到任务 id（这一步很快，同步返回给调用方）
        Long taskId = dtsClient.submit(DtsTaskClient.SubmitReq.builder()
                .scene(exportMeta.getScene())
                .type(DtsTaskClient.DtsTaskConsumer.Type.EXPORT)
                .filename(filename)
                .url("")
                .build());
        // 2. 生成文件 + 上传 OSS + 回写任务等重活在后台线程执行，请求立即拿到 taskId 返回
        executor.execute(() -> {
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                long rowCount = write(out);
                OssClient.UploadResp resp = ossClient.putByteObject(OssClient.UploadStreamReq.builder()
                        .bytes(out.toByteArray())
                        .fileName(filename)
                        .contentType(contentType())
                        .fileSize((long) out.size())
                        .bizType("export")
                        .bizNo(String.valueOf(taskId))
                        .build());
                dtsClient.success(DtsTaskClient.SuccessReq.builder()
                        .id(taskId)
                        .url(resp.getUrl())
                        .rowCount((int) rowCount)
                        .build());
            } catch (Exception e) {
                log.warn("导出任务[{}]失败", taskId, e);
                dtsClient.fail(DtsTaskClient.FailReq.builder()
                        .id(taskId)
                        .failMsg(e.getMessage())
                        .build());
            }
        });
        return taskId;
    }

    @Override
    public void exportSync(OutputStream outputStream) {
        write(outputStream);
    }

    private long write(OutputStream outputStream) {

        ExcelWriter writer = EasyExcel.write(outputStream)
                .excelType(Optional.ofNullable(exportMeta.getType()).orElse(ExcelTypeEnum.XLSX))
                .build();

        long total = 0;
        for (int i = 0; i < exportMeta.getMetas().size(); i++) {
            total += doSingle(writer, exportMeta.getMetas().get(i));
        }
        writer.finish();
        return total;
    }

    private String contentType() {
        return exportMeta.getType() == ExcelTypeEnum.XLS
                ? "application/vnd.ms-excel"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    }

    private long doSingle(ExcelWriter writer, ExportSheetMeta sheetMeta) {
        List<List<ExportSheetMeta.Header>> flatHeaders = sheetMeta.getFlatHeaders();
        // EasyExcel 会原地补齐表头（缺层级的列复制最后一级），因此这里必须是可变 List
        List<List<String>> head = flatHeaders.stream()
                .map(columns -> new ArrayList<>(columns.stream().map(ExportSheetMeta.Header::getName).toList()))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        WriteSheet sheet = EasyExcel.writerSheet(sheetMeta.getSheetName())
                .head(head)
                .registerWriteHandler(new HeaderStyleCellWriteHandler(flatHeaders))
                .build();

        Integer limit = sheetMeta.getLimit();
        long written = 0;
        boolean wroteAny = false;
        boolean truncated = false;
        int pageNum = PageReq.DEFAULT_PAGE_NUMBER;
        while (true) {
            // 兼容 listValueSupplier（其会被包装成单页）
            PageResp<Object> page = sheetMeta.getValueSupplier().apply(pageNum);
            List<Object> data = page.getData();
            if (CollectionUtils.isEmpty(data)) {
                break;
            }
            if (limit != null) {
                long remain = limit - written;
                // 已写满 limit 但仍有数据，说明被截断
                if (remain <= 0) {
                    truncated = true;
                    break;
                }
                // 本页超过剩余额度：截断到 limit
                if (data.size() > remain) {
                    writer.write(buildRows(data.subList(0, (int) remain), flatHeaders), sheet);
                    written += remain;
                    wroteAny = true;
                    truncated = true;
                    break;
                }
            }
            writer.write(buildRows(data, flatHeaders), sheet);
            written += data.size();
            wroteAny = true;
            // 返回条数小于页大小（或页大小非法）即为末页
            if (page.getSize() <= 0 || data.size() < page.getSize()) {
                break;
            }
            pageNum++;
        }
        if (truncated) {
            writer.write(List.of(List.of("导出条数超过限制[" + limit + "]")), sheet);
        }
        if (!wroteAny && !truncated) {
            // 无数据时 EasyExcel 不会创建 sheet，这里写一个空行以生成 sheet 与表头
            writer.write(List.of(new ArrayList<>()), sheet);
        }
        return written;
    }

    /**
     * 按 flatHeaders 的 jsonPointer 从每行原始数据取值，并按 valueType 转换为列数据。
     * 每一行是一个 List，元素顺序与表头列顺序一致，可直接交给 EasyExcel 写入。
     */
    private static List<List<Object>> buildRows(List<Object> data,
                                                List<List<ExportSheetMeta.Header>> flatHeaders) {
        if (CollectionUtils.isEmpty(data)) {
            return List.of();
        }
        // jsonPointer / valueType 只定义在叶子表头上
        List<ExportSheetMeta.Header> leafHeaders = flatHeaders.stream()
                .map(column -> column.get(column.size() - 1))
                .toList();
        List<List<Object>> rows = new ArrayList<>(data.size());
        for (Object item : data) {
            JsonNode root = JsonUtil.toTree(item);
            List<Object> row = new ArrayList<>(leafHeaders.size());
            for (ExportSheetMeta.Header header : leafHeaders) {
                row.add(extractValue(root, header));
            }
            rows.add(row);
        }
        return rows;
    }


    private static Object extractValue(JsonNode root, ExportSheetMeta.Header header) {
        JsonNode node = root == null ? null : root.at(header.getJsonPointer());
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        return VALUE_EXTRACTORS.get(header.getValueType()).apply(node, header.getFormatter());
    }

    private static String text(JsonNode node) {
        return node.asString().trim();
    }

    private static BigDecimal toBigDecimal(JsonNode node) {
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String value = StringUtils.strip(StringUtils.replaceEach(text(node), DECIMAL_SEARCH, DECIMAL_REPLATE));
        return value.isEmpty() ? null : new BigDecimal(value);
    }


    private static LocalDateTime toLocalDateTime(JsonNode node, String formatter) {
        if (node.isNumber()) {
            return LocalDateTime.ofInstant(Instant.ofEpochMilli(node.asLong()), ZoneId.systemDefault());
        }
        String value = text(node);
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException ignored) {
            return LocalDateTime.parse(value, DateTimeFormatter.ofPattern(formatter));
        }
    }

    /**
     * 按 flatHeaders 中每列的 valueType / formatter 动态设置单元格格式（日期、百分比等）。
     * 不同 sheet 的表头不同，因此每个 sheet 单独构建一个 handler。
     */
    private static final class HeaderStyleCellWriteHandler implements CellWriteHandler {
        private final List<List<ExportSheetMeta.Header>> flatHeaders;
        // workbook -> (formatter模式 -> CellStyle)，避免每个单元格都新建样式导致样式数超限
        private final Map<Workbook, Map<String, CellStyle>> styleCache = new IdentityHashMap<>();

        private HeaderStyleCellWriteHandler(List<List<ExportSheetMeta.Header>> flatHeaders) {
            this.flatHeaders = flatHeaders;
        }

        @Override
        public void afterCellDispose(CellWriteHandlerContext context) {
            if (Boolean.TRUE.equals(context.getHead())) {
                return;
            }
            Integer columnIndex = context.getColumnIndex();
            if (columnIndex == null || columnIndex < 0 || columnIndex >= flatHeaders.size()) {
                return;
            }
            List<ExportSheetMeta.Header> column = flatHeaders.get(columnIndex);
            String formatter = column.get(column.size() - 1).getFormatter();
            if (StringUtils.isEmpty(formatter)) {
                return;
            }
            Cell cell = context.getCell();
            Workbook workbook = cell.getSheet().getWorkbook();
            CellStyle style = styleCache.computeIfAbsent(workbook, k -> new HashMap<>())
                    .computeIfAbsent(formatter, pattern -> {
                        CellStyle s = workbook.createCellStyle();
                        s.setDataFormat(workbook.createDataFormat().getFormat(pattern));
                        return s;
                    });
            cell.setCellStyle(style);
        }
    }

}
