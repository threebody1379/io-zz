package io.zz.report.def.support;

import io.zz.report.def.dsl.ReportDsl;
import io.zz.report.engine.SplResult;
import io.zz.support.common.json.JsonUtil;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 执行结果表头：引擎只回传列名，需要按 DSL 字段的显示名回填，避免前端出现 merchant_name 这类原始列名。
 */
class ReportQueryRunnerTest {

    @Test
    void applyColumnLabelsUsesFieldLabelsIgnoringCase() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [
                    {"column": "merchant_name", "alias": "merchant_name", "label": "商户名称"},
                    {"column": "order_paid_amount", "alias": "order_paid_amount", "label": "付款金额"},
                    {"column": "order.order_time", "fn": "DATE", "label": "订单日期"},
                    {"column": "no_label_column"}
                  ]
                }
                """, ReportDsl.class);

        // 模拟引擎返回：列名大小写不一致、函数列用默认别名
        SplResult result = SplResult.builder()
                .columns(new ArrayList<>(List.of(
                        new SplResult.ColumnMeta("MERCHANT_NAME", "MERCHANT_NAME", "VARCHAR"),
                        new SplResult.ColumnMeta("order_paid_amount", "order_paid_amount", "DECIMAL"),
                        new SplResult.ColumnMeta("date_order_time", "date_order_time", "DATE"),
                        new SplResult.ColumnMeta("no_label_column", "no_label_column", "VARCHAR"))))
                .rows(List.of())
                .build();

        ReportQueryRunner.applyColumnLabels(dsl, result);

        assertEquals("商户名称", result.getColumns().get(0).getLabel());
        assertEquals("付款金额", result.getColumns().get(1).getLabel());
        assertEquals("订单日期", result.getColumns().get(2).getLabel());
        // 未配置显示名的字段保留引擎原始列名
        assertEquals("no_label_column", result.getColumns().get(3).getLabel());
    }
}
