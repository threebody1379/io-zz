package io.zz.report.engine;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JDBC 结果集 → {@link SplResult} 的统一映射。
 * <p>
 * SPL 引擎与设计器预览共用，保证两处返回的列名、重名后缀与值类型序列化规则一致。
 */
public final class ResultSetConverter {

    private ResultSetConverter() {
    }

    public static SplResult read(ResultSet rs, int maxRows) throws SQLException {
        ResultSetMetaData metaData = rs.getMetaData();
        int columnCount = metaData.getColumnCount();
        List<SplResult.ColumnMeta> columns = new ArrayList<>(columnCount);
        List<String> keys = new ArrayList<>(columnCount);
        for (int i = 1; i <= columnCount; i++) {
            String label = metaData.getColumnLabel(i);
            String key = label;
            int seq = 2;
            while (keys.contains(key)) {
                key = label + "_" + seq++;
            }
            keys.add(key);
            columns.add(SplResult.ColumnMeta.builder()
                    .name(key)
                    .label(label)
                    .type(metaData.getColumnTypeName(i))
                    .build());
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        while (rows.size() < maxRows && rs.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= columnCount; i++) {
                row.put(keys.get(i - 1), toJsonValue(rs.getObject(i)));
            }
            rows.add(row);
        }
        return SplResult.builder().columns(columns).rows(rows).build();
    }

    /**
     * 引擎/驱动可能返回私有类型（序表、游标、时间戳等），统一退化成可 JSON 序列化的基础类型。
     */
    private static Object toJsonValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toString();
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof java.sql.Time time) {
            return time.toLocalTime().toString();
        }
        if (value instanceof byte[] bytes) {
            return Base64.getEncoder().encodeToString(bytes);
        }
        if (value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Temporal || value instanceof Date || value instanceof Enum<?>) {
            return String.valueOf(value);
        }
        return String.valueOf(value);
    }
}
