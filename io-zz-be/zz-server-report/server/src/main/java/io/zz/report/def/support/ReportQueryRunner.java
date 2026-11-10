package io.zz.report.def.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.report.def.dao.ReportDataSourceMapper;
import io.zz.report.def.dsl.ReportDsl;
import io.zz.report.def.dsl.ReportDslTranslator;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.engine.SplEngine;
import io.zz.report.engine.SplResult;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 数据集查询执行器：报表与数据集执行共用同一条链路（DSL → SPL → 润乾引擎）。
 * <p>
 * 列表报表、大屏图表的取数最终都落到这里，保证 SPL 侧只有一份翻译口径。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReportQueryRunner {

    private final ReportDslTranslator dslTranslator;
    private final ReportDataSourceMapper dataSourceMapper;
    private final SplEngine splEngine;
    private final SplConfigManager splConfigManager;

    /**
     * 执行一份查询定义：DSL 优先（命名参数进 DSL），否则用手写 SPL（位置参数）。
     *
     * @param datasetCode 数据集编码，仅用于日志与错误提示
     */
    public SplResult execute(String datasetCode,
                             String dslJson,
                             String spl,
                             Map<String, Object> params,
                             List<Object> args,
                             Integer limitSize) {
        String statement = spl;
        List<Object> boundArgs = args;
        ReportDsl dsl = null;
        if (StringUtils.hasText(dslJson)) {
            dsl = dslTranslator.parse(dslJson);
            statement = dslTranslator.translate(dsl, Optional.ofNullable(params).orElse(Map.of()),
                    dialectOf(dsl.getDataSource()));
            boundArgs = List.of();
        }
        Zssert.checkStringNotEmpty(statement, "数据集 " + datasetCode + " 未配置查询 DSL 或手写 SPL");

        SplResult result = splEngine.execute(statement, boundArgs, limitSize, splConfigManager.currentConfigPath());
        if (dsl != null) {
            applyColumnLabels(dsl, result);
        }
        log.debug("数据集查询完成, dataset={}, rows={}, spl={}", datasetCode, result.getRowCount(), statement);
        return result;
    }

    /**
     * 用 DSL 字段配置的显示名回填结果列标签：引擎只回传列名，
     * 表头展示（报表执行、大屏图表、数据预览）统一取数据集里的中文名。
     */
    static void applyColumnLabels(ReportDsl dsl, SplResult result) {
        List<ReportDsl.Field> fields = dsl.getFields();
        if (fields == null || fields.isEmpty() || result.getColumns() == null) {
            return;
        }
        Map<String, String> labels = new HashMap<>();
        for (ReportDsl.Field field : fields) {
            if (field == null || !StringUtils.hasText(field.getLabel())) {
                continue;
            }
            String alias = ReportDslTranslator.outputAliasOf(field);
            if (StringUtils.hasText(alias)) {
                labels.put(alias.toLowerCase(Locale.ROOT), field.getLabel());
            }
        }
        if (labels.isEmpty()) {
            return;
        }
        for (SplResult.ColumnMeta column : result.getColumns()) {
            if (column.getName() == null) {
                continue;
            }
            String label = labels.get(column.getName().toLowerCase(Locale.ROOT));
            if (label != null) {
                column.setLabel(label);
            }
        }
    }

    /**
     * 按 DSL 引用的数据源类型决定 SQL 方言：既决定标识符引用符，也决定字段函数写法。
     * 数据源查不到时按 OTHER 处理，交给 SPL 报原始的连接错误。
     */
    public ReportDslTranslator.SqlDialect dialectOf(String dataSourceCode) {
        if (!StringUtils.hasText(dataSourceCode)) {
            return ReportDslTranslator.SqlDialect.OTHER;
        }
        ReportDataSource dataSource = dataSourceMapper.selectOne(Wrappers.<ReportDataSource>lambdaQuery()
                .eq(ReportDataSource::getCode, dataSourceCode)
                .last("limit 1"));
        return dataSource == null
                ? ReportDslTranslator.SqlDialect.OTHER
                : ReportDslTranslator.dialectOf(dataSource.getType());
    }

    /** 数据源存在性校验（数据集保存时使用） */
    public void requireDataSource(String dataSourceCode) {
        Zssert.check(StringUtils.hasText(dataSourceCode), ResultCode.INVALID_PARAMS, "数据源编码不能为空");
        ReportDataSource dataSource = dataSourceMapper.selectOne(Wrappers.<ReportDataSource>lambdaQuery()
                .eq(ReportDataSource::getCode, dataSourceCode)
                .last("limit 1"));
        Zssert.checkNonNull(dataSource, "数据源不存在: " + dataSourceCode);
    }
}
