package io.zz.report.def.support;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据源字段元数据，供报表设计器选字段/配过滤。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ColumnMeta {

    private String columnName;

    private String typeName;

    private Boolean nullable;

    private String remarks;
}
