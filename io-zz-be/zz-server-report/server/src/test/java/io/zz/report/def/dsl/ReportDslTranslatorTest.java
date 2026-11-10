package io.zz.report.def.dsl;

import io.zz.report.def.entity.DataSourceType;
import io.zz.support.common.json.JsonUtil;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportDslTranslatorTest {

    private final ReportDslTranslator translator = new ReportDslTranslator();

    @Test
    void translateListDsl() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "zz_report",
                  "table": "t_order",
                  "fields": [
                    {"column": "dept_id", "alias": "deptId"},
                    {"column": "amount", "alias": "total", "agg": "SUM"}
                  ],
                  "where": {
                    "logic": "AND",
                    "nodes": [
                      {"filter": {"field": "dept_id", "op": "EQ", "value": 1}},
                      {"filter": {"field": "create_time", "op": "GE", "param": "startTime"}}
                    ]
                  },
                  "groupBy": [{"field": "dept_id"}],
                  "orderBy": [{"field": "total", "direction": "DESC"}],
                  "limit": 10
                }
                """, ReportDsl.class);

        String spl = translator.translate(dsl, Map.of("startTime", "2026-11-01"));

        assertTrue(spl.startsWith("=connect(\"zz_report\").query(\"select "));
        assertTrue(spl.contains("select dept_id as deptId, sum(amount) as total from t_order"));
        assertTrue(spl.contains("dept_id = 1"));
        assertTrue(spl.contains("create_time >= '2026-11-01'"));
        assertTrue(spl.contains("group by dept_id"));
        assertTrue(spl.contains("order by total desc"));
        assertTrue(spl.contains("limit 10"));
    }

    @Test
    void translateScreenDslWithBetweenAndIn() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "pg_main",
                  "table": "public.t_order",
                  "fields": [
                    {"column": "dept_id", "alias": "deptId", "role": "DIMENSION"},
                    {"column": "id", "alias": "orderCount", "agg": "COUNT", "role": "MEASURE"}
                  ],
                  "where": {
                    "logic": "AND",
                    "nodes": [
                      {"filter": {"field": "create_time", "op": "BETWEEN", "param": "range"}},
                      {"filter": {"field": "status", "op": "IN", "value": ["PAID", "DONE"]}}
                    ]
                  },
                  "groupBy": [{"field": "dept_id"}],
                  "limit": 20
                }
                """, ReportDsl.class);

        String spl = translator.translate(dsl, Map.of("range", List.of("2026-11-01", "2026-11-30")));

        assertTrue(spl.contains("from public.t_order"));
        assertTrue(spl.contains("create_time between '2026-11-01' and '2026-11-30'"));
        assertTrue(spl.contains("status in ('PAID', 'DONE')"));
        assertTrue(spl.contains("count(id) as orderCount"));
    }

    @Test
    void escapeStringLiteral() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "zz_report",
                  "table": "t_order",
                  "fields": [{"column": "id"}],
                  "where": {"nodes": [{"filter": {"field": "name", "op": "EQ", "value": "x' or '1'='1"}}]}
                }
                """, ReportDsl.class);

        String spl = translator.translate(dsl, Map.of());

        assertTrue(spl.contains("name = 'x'' or ''1''=''1'"));
    }

    @Test
    void rejectUnsafeIdentifier() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "zz_report",
                  "table": "t_order; drop table t_order",
                  "fields": [{"column": "id"}]
                }
                """, ReportDsl.class);

        assertThrows(RuntimeException.class, () -> translator.validate(dsl));
        assertThrows(RuntimeException.class, () -> translator.translate(dsl, Map.of()));
    }

    @Test
    void quoteReservedWordTableForMysql() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "zz_ecs",
                  "table": "order",
                  "fields": [{"column": "merchant_id"}, {"column": "pay_amount"}],
                  "orderBy": [{"field": "pay_amount", "direction": "DESC"}],
                  "limit": 100
                }
                """, ReportDsl.class);

        String spl = translator.translate(dsl, Map.of(),
                ReportDslTranslator.quoteOf(DataSourceType.MYSQL));

        assertTrue(spl.contains(
                "select `merchant_id` as `merchant_id`, `pay_amount` as `pay_amount` from `order`"));
        assertTrue(spl.contains("order by `pay_amount` desc"));
        assertTrue(spl.contains("limit 100"));
    }

    @Test
    void quoteSchemaTableForPostgresql() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "pg_main",
                  "table": "public.t_order",
                  "fields": [{"column": "id", "alias": "orderId"}],
                  "where": {"nodes": [{"filter": {"field": "status", "op": "IN", "value": ["PAID"]}}]}
                }
                """, ReportDsl.class);

        String sql = translator.toPreviewSql(dsl, Map.of(),
                ReportDslTranslator.quoteOf(DataSourceType.POSTGRESQL));

        assertTrue(sql.contains("select \"id\" as \"orderId\" from \"public\".\"t_order\""));
        assertTrue(sql.contains("\"status\" in ('PAID')"));
    }

    @Test
    void translateJoinDslForMysql() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "zz_ecs",
                  "table": "order",
                  "alias": "o",
                  "joins": [
                    {
                      "type": "LEFT",
                      "table": "merchant",
                      "alias": "m",
                      "on": [{"left": "o.merchant_id", "right": "m.id"}]
                    }
                  ],
                  "fields": [
                    {"column": "m.name", "alias": "merchantName"},
                    {"column": "o.pay_amount", "alias": "amount", "agg": "SUM"}
                  ],
                  "where": {"nodes": [{"filter": {"field": "o.status", "op": "EQ", "value": "PAID"}}]},
                  "groupBy": [{"field": "m.name"}],
                  "orderBy": [{"field": "amount", "direction": "DESC"}],
                  "limit": 50
                }
                """, ReportDsl.class);

        String sql = translator.toPreviewSql(dsl, Map.of(), "`");

        assertEquals("select `m`.`name` as `merchantName`, sum(`o`.`pay_amount`) as `amount`"
                + " from `order` `o` left join `merchant` `m` on `o`.`merchant_id` = `m`.`id`"
                + " where `o`.`status` = 'PAID' group by `m`.`name` order by `amount` desc limit 50", sql);
    }

    @Test
    void joinWithoutBaseAliasUsesRawColumn() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "order",
                  "joins": [
                    {
                      "table": "merchant",
                      "alias": "m",
                      "on": [{"left": "merchant_id", "right": "m.id"}]
                    }
                  ],
                  "fields": [{"column": "m.name"}]
                }
                """, ReportDsl.class);

        String sql = translator.toPreviewSql(dsl, Map.of(), "`");

        assertEquals("select `m`.`name` as `name` from `order` inner join `merchant` `m`"
                + " on `merchant_id` = `m`.`id`", sql);
    }

    @Test
    void joinRejectsUndefinedAliasAndDuplicateAlias() {
        ReportDsl undefinedAlias = JsonUtil.toObject("""
                {
                  "table": "order",
                  "alias": "o",
                  "fields": [{"column": "x.pay_amount"}]
                }
                """, ReportDsl.class);
        assertThrows(RuntimeException.class, () -> translator.toPreviewSql(undefinedAlias, Map.of(), "`"));

        ReportDsl duplicateAlias = JsonUtil.toObject("""
                {
                  "table": "order",
                  "alias": "o",
                  "joins": [
                    {"table": "merchant", "alias": "o", "on": [{"left": "merchant_id", "right": "id"}]}
                  ],
                  "fields": [{"column": "o.id"}]
                }
                """, ReportDsl.class);
        assertThrows(RuntimeException.class, () -> translator.toPreviewSql(duplicateAlias, Map.of(), "`"));
    }

    @Test
    void previewSqlSkipsMissingParamConditions() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [{"column": "id", "alias": "orderId"}],
                  "where": {
                    "logic": "AND",
                    "nodes": [
                      {"filter": {"field": "status", "op": "EQ", "value": "PAID"}},
                      {"filter": {"field": "create_time", "op": "GE", "param": "startTime"}}
                    ]
                  },
                  "limit": 20
                }
                """, ReportDsl.class);

        // 设计器里参数还没配值：参数条件跳过，其余条件保留
        String sql = translator.toPreviewSql(dsl, Map.of());
        assertTrue(sql.contains("status = 'PAID'"));
        assertTrue(!sql.contains("create_time"));
        assertTrue(sql.contains("limit 20"));

        // 参数传值后正常参与过滤
        String sqlWithParam = translator.toPreviewSql(dsl, Map.of("startTime", "2026-11-01"));
        assertTrue(sqlWithParam.contains("create_time >= '2026-11-01'"));
    }

    @Test
    void missingParamFailsOnlyOnExecute() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "zz_report",
                  "table": "t_order",
                  "fields": [{"column": "id"}],
                  "where": {"nodes": [{"filter": {"field": "create_time", "op": "GE", "param": "startTime"}}]}
                }
                """, ReportDsl.class);

        // 保存时只校验结构，不要求运行参数已传
        translator.validate(dsl);
        assertThrows(RuntimeException.class, () -> translator.translate(dsl, Map.of()));
    }

    @Test
    void translateOrConditionGroup() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [{"column": "id"}],
                  "where": {
                    "logic": "OR",
                    "nodes": [
                      {"filter": {"field": "status", "op": "EQ", "value": "PAID"}},
                      {"filter": {"field": "status", "op": "EQ", "value": "DONE"}}
                    ]
                  }
                }
                """, ReportDsl.class);

        assertEquals("select id as id from t_order where (status = 'PAID' or status = 'DONE')",
                translator.toPreviewSql(dsl, Map.of()));
    }

    @Test
    void translateNestedGroupWithNot() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [{"column": "id"}],
                  "where": {
                    "logic": "AND",
                    "nodes": [
                      {"filter": {"field": "dept_id", "op": "EQ", "value": 1}},
                      {"group": {
                        "logic": "OR",
                        "negated": true,
                        "nodes": [
                          {"filter": {"field": "status", "op": "EQ", "value": "CANCELLED"}},
                          {"filter": {"field": "status", "op": "EQ", "value": "REFUNDED"}}
                        ]
                      }}
                    ]
                  }
                }
                """, ReportDsl.class);

        assertEquals("select id as id from t_order"
                        + " where (dept_id = 1 and not (status = 'CANCELLED' or status = 'REFUNDED'))",
                translator.toPreviewSql(dsl, Map.of()));
    }

    @Test
    void emptyNestedGroupIsDropped() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [{"column": "id"}],
                  "where": {
                    "logic": "AND",
                    "nodes": [
                      {"filter": {"field": "status", "op": "EQ", "value": "PAID"}},
                      {"group": {"logic": "OR", "nodes": [
                        {"filter": {"field": "create_time", "op": "GE", "param": "startTime"}}
                      ]}}
                    ]
                  }
                }
                """, ReportDsl.class);

        assertEquals("select id as id from t_order where status = 'PAID'",
                translator.toPreviewSql(dsl, Map.of()));
        assertTrue(translator.toPreviewSql(dsl, Map.of("startTime", "2026-11-01"))
                .contains("create_time >= '2026-11-01'"));
    }

    @Test
    void rejectConditionNodeWithBothFilterAndGroup() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [{"column": "id"}],
                  "where": {"nodes": [{
                    "filter": {"field": "status", "op": "EQ", "value": "PAID"},
                    "group": {"logic": "OR", "nodes": []}
                  }]}
                }
                """, ReportDsl.class);

        assertThrows(RuntimeException.class, () -> translator.toPreviewSql(dsl, Map.of()));
    }

    @Test
    void translateDateFunctionInEveryClause() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "zz_ecs",
                  "table": "order",
                  "alias": "o",
                  "fields": [
                    {"column": "o.create_time", "fn": "DATE", "alias": "day"},
                    {"column": "o.pay_amount", "alias": "amount", "agg": "SUM"}
                  ],
                  "where": {"nodes": [{"filter": {
                    "field": "o.create_time", "fn": "DATE", "op": "GE", "value": "2026-11-01"
                  }}]},
                  "groupBy": [{"field": "o.create_time", "fn": "DATE"}],
                  "orderBy": [{"field": "o.create_time", "fn": "DATE", "direction": "DESC"}],
                  "limit": 20
                }
                """, ReportDsl.class);

        String sql = translator.toPreviewSql(dsl, Map.of(), DataSourceType.MYSQL);

        assertEquals("select cast(`o`.`create_time` as date) as `day`, sum(`o`.`pay_amount`) as `amount`"
                        + " from `order` `o`"
                        + " where cast(`o`.`create_time` as date) >= '2026-11-01'"
                        + " group by cast(`o`.`create_time` as date)"
                        + " order by cast(`o`.`create_time` as date) desc limit 20", sql);
    }

    @Test
    void functionFieldGetsDistinctDefaultAlias() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [
                    {"column": "create_time"},
                    {"column": "create_time", "fn": "DATE"}
                  ]
                }
                """, ReportDsl.class);

        assertEquals("select create_time as create_time,"
                        + " cast(create_time as date) as date_create_time from t_order",
                translator.toPreviewSql(dsl, Map.of()));
    }

    @Test
    void renderCommonFunctionsByDialect() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [
                    {"column": "create_time", "fn": "YEAR", "alias": "y"},
                    {"column": "name", "fn": "LENGTH", "alias": "len"},
                    {"column": "amount", "fn": "ROUND", "alias": "amt"}
                  ]
                }
                """, ReportDsl.class);

        assertEquals("select extract(year from create_time) as y,"
                        + " length(name) as len, round(amount) as amt from t_order",
                translator.toPreviewSql(dsl, Map.of()));

        String sqlServer = translator.toPreviewSql(dsl, Map.of(), DataSourceType.SQL_SERVER);
        assertTrue(sqlServer.contains("datepart(year, \"create_time\")"));
        assertTrue(sqlServer.contains("len(\"name\")"));
        assertTrue(sqlServer.contains("round(\"amount\", 0)"));
    }

}
