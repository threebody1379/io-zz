package io.zz.report.engine;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * SPL 执行结果：列名元数据 + 行数据（每行按列名索引），可直接交给前端表格渲染。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SplResult {

    private List<ColumnMeta> columns;

    private List<Map<String, Object>> rows;

    /** 引擎执行耗时（毫秒） */
    private long elapsedMillis;

    public int getRowCount() {
        return rows == null ? 0 : rows.size();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ColumnMeta {
        /** 结果集列名（重名时带序号后缀，作为行 Map 的 key） */
        private String name;
        /** 原始列标签 */
        private String label;
        /** JDBC 类型名，供前端判断数值/日期列的展示方式 */
        private String type;
    }
}
