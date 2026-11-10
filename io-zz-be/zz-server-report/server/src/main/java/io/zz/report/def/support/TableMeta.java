package io.zz.report.def.support;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据源表/视图元数据，供报表设计器选表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TableMeta {

    private String tableName;

    /** TABLE / VIEW */
    private String tableType;

    private String tableSchema;

    private String remarks;
}
