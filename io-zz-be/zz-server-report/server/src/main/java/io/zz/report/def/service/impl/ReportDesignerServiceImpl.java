package io.zz.report.def.service.impl;

import io.zz.report.def.dao.ReportDataSourceMapper;
import io.zz.report.def.dsl.ReportDsl;
import io.zz.report.def.dsl.ReportDslTranslator;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.def.service.ReportDesignerService;
import io.zz.report.def.support.ColumnMeta;
import io.zz.report.def.support.JdbcMetadataReader;
import io.zz.report.def.support.JdbcQueryExecutor;
import io.zz.report.def.support.TableMeta;
import io.zz.report.engine.SplResult;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportDesignerServiceImpl implements ReportDesignerService {

    private static final int DEFAULT_PREVIEW_ROWS = 100;

    private static final int MAX_PREVIEW_ROWS = 500;

    private final ReportDataSourceMapper dataSourceMapper;
    private final JdbcMetadataReader metadataReader;
    private final JdbcQueryExecutor queryExecutor;
    private final ReportDslTranslator dslTranslator;

    @Override
    public List<TableMeta> tables(Long dataSourceId) {
        return metadataReader.listTables(requireDataSource(dataSourceId));
    }

    @Override
    public List<ColumnMeta> columns(Long dataSourceId, String table) {
        Zssert.checkStringNotEmpty(table, "表名不能为空");
        return metadataReader.listColumns(requireDataSource(dataSourceId), table.trim());
    }

    @Override
    public SplResult preview(PreviewReq req) {
        Zssert.checkNonNull(req, "预览请求不能为空");
        ReportDataSource dataSource = requireDataSource(req.getDataSourceId());
        Zssert.checkStringNotEmpty(req.getDsl(), "查询 DSL 不能为空");

        ReportDsl dsl = dslTranslator.parse(req.getDsl());
        String sql = dslTranslator.toPreviewSql(dsl,
                Optional.ofNullable(req.getParams()).orElse(Map.of()),
                dataSource.getType());
        SplResult result = queryExecutor.execute(dataSource, sql, resolvePreviewRows(req.getLimitSize()));
        log.debug("设计器预览完成, dataSource={}, sql={}, rows={}",
                dataSource.getCode(), sql, result.getRowCount());
        return result;
    }

    private int resolvePreviewRows(Integer limitSize) {
        int rows = limitSize == null ? DEFAULT_PREVIEW_ROWS : limitSize;
        Zssert.check(rows > 0, ResultCode.INVALID_PARAMS, "预览行数必须大于 0");
        return Math.min(rows, MAX_PREVIEW_ROWS);
    }

    private ReportDataSource requireDataSource(Long dataSourceId) {
        Zssert.checkNonNull(dataSourceId, "数据源不能为空");
        return Optional.ofNullable(dataSourceMapper.selectById(dataSourceId))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }
}
