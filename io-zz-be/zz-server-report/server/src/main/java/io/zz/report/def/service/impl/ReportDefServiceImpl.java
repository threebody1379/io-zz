package io.zz.report.def.service.impl;

import com.alibaba.excel.support.ExcelTypeEnum;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.report.def.dao.ReportDefMapper;
import io.zz.report.def.entity.ReportDataset;
import io.zz.report.def.entity.ReportDef;
import io.zz.report.def.service.ReportBeanConverter;
import io.zz.report.def.service.ReportCategoryService;
import io.zz.report.def.service.ReportDatasetService;
import io.zz.report.def.service.ReportDefService;
import io.zz.report.def.support.ReportQueryRunner;
import io.zz.report.engine.SplProperties;
import io.zz.report.engine.SplResult;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.excel.exportor.ExportSheetMeta;
import io.zz.support.excel.exportor.Exporter;
import io.zz.support.excel.exportor.ExporterBuilder;
import io.zz.support.excel.exportor.ExporterBuilder.ExportMeta;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportDefServiceImpl extends ServiceImpl<ReportDefMapper, ReportDef> implements ReportDefService {

    private final ReportBeanConverter beanConverter;
    private final ReportCategoryService reportCategoryService;
    private final ReportDatasetService reportDatasetService;
    private final ReportQueryRunner queryRunner;
    private final ExporterBuilder exporterBuilder;
    private final SplProperties splProperties;

    /** 文件名 / Sheet 名里不允许出现的字符（Excel 与常见文件系统共用一份规则） */
    private static final String ILLEGAL_NAME_CHARS = "[\\\\/:*?\"<>|\\[\\]]";
    /** Excel Sheet 名长度上限 */
    private static final int SHEET_NAME_MAX_LENGTH = 31;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ReportDef reportDef = req.getReportDef();
        Zssert.checkNonNull(reportDef, "报表定义不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(reportDef.getCode(), "报表编码不能为空");

        // 报表分类：必填且必须引用存在的动态分类（report_category）
        Zssert.checkNonNull(reportDef.getCategoryId(), "报表分类不能为空");
        Zssert.check(reportCategoryService.exists(reportDef.getCategoryId()),
                ResultCode.INVALID_PARAMS, "报表分类不存在");

        // 报表不再自带查询，数据一律来自数据集：
        // 列表报表必须引用一个数据集；大屏报表由画布组件各自引用（可多个），报表级数据集可空
        ReportDef.ReportMode mode = Optional.ofNullable(reportDef.getMode()).orElse(ReportDef.ReportMode.LIST);
        if (mode == ReportDef.ReportMode.SCREEN) {
            if (reportDef.getDatasetId() != null && reportDef.getDatasetId() > 0) {
                reportDatasetService.requireById(reportDef.getDatasetId());
            }
        } else {
            Zssert.check(reportDef.getDatasetId() != null && reportDef.getDatasetId() > 0,
                    ResultCode.INVALID_PARAMS, "请选择报表数据集");
            reportDatasetService.requireById(reportDef.getDatasetId());
        }

        if (StringUtils.hasText(reportDef.getViewConfig())) {
            // 展示配置由前端定义，这里只校验 JSON 合法（执行时再解析引用的数据集）
            resolveDatasetIds(reportDef.getViewConfig());
        } else {
            // 更新时不传展示配置表示沿用旧值
            reportDef.setViewConfig(null);
        }

        if (reportDef.getId() == null) {
            reportDef.setMode(mode);
            reportDef.setStatus(Optional.ofNullable(reportDef.getStatus()).orElse(EnableEnum.ENABLE));
            reportDef.setCreator(req.getOperator().getOperatorName());
            reportDef.setCreatorId(req.getOperator().getOperatorId());
            reportDef.setModifier(req.getOperator().getOperatorName());
            reportDef.setModifierId(req.getOperator().getOperatorId());
            save(reportDef);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(reportDef, "id");
            reportDef.setModifier(req.getOperator().getOperatorName());
            reportDef.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(reportDef);
            }
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<ReportDef> nullUpdater = Wrappers.<ReportDef>update().eq("id", reportDef.getId());
                req.getUpdateNullFields().forEach(field -> nullUpdater
                        .set(EntityColumnUtils.columnOf(ReportDef.class, field), null));
                update(nullUpdater);
            }
        }

        ReportDefDTO upserted = list(ListReq.builder().id(reportDef.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().reportDef(upserted).build();
    }

    @Override
    public ReportResult execute(ExecuteReq req) {
        ResolvedReport resolved = resolveReport(req);
        ReportDataset dataset = resolved.dataset();
        SplResult result = queryRunner.execute(dataset.getCode(), dataset.getDsl(), dataset.getSpl(),
                req.getParams(), req.getArgs(), req.getLimitSize());

        return ReportResult.builder()
                .code(resolved.reportDef().getCode())
                .name(resolved.reportDef().getName())
                .mode(resolved.mode())
                .columns(result.getColumns())
                .rows(result.getRows())
                .rowCount(result.getRowCount())
                .elapsedMillis(result.getElapsedMillis())
                .build();
    }

    /**
     * 异步导出列表报表：只做一次性取数（报表查询没有 offset，无法按页拉取），
     * 生成 Excel 与上传 OSS 由 excel-support-lib 在后台线程完成，此处立即返回 DTS 任务 id。
     */
    @Override
    public Long exportAsync(ExecuteReq req) {
        ResolvedReport resolved = resolveReport(req);
        Zssert.check(resolved.mode() == ReportDef.ReportMode.LIST,
                ResultCode.INVALID_PARAMS, "仅列表报表支持导出");

        ReportDataset dataset = resolved.dataset();
        int limit = exportLimit(req.getLimitSize());
        // Excel 表头必须在提交任务前确定，而列名/列类型只存在于执行结果里：
        // 先用 limitSize=1 的探测查询取列元数据（只回一行，比全量查询轻得多）
        SplResult probe = queryRunner.execute(dataset.getCode(), dataset.getDsl(), dataset.getSpl(),
                req.getParams(), req.getArgs(), 1);
        List<ExportSheetMeta.Header> headers = exportHeaders(resolved.reportDef().getViewConfig(),
                probe.getColumns());
        Zssert.checkNotEmpty(headers, "数据集未返回任何列，无法导出");

        String reportName = Optional.ofNullable(resolved.reportDef().getName())
                .filter(StringUtils::hasText)
                .orElse(resolved.reportDef().getCode());
        Exporter exporter = exporterBuilder.build(ExportMeta.builder()
                .scene("报表导出-" + reportName)
                .filename(fileSafeName(reportName) + ".xlsx")
                .type(ExcelTypeEnum.XLSX)
                .appendTimeToFilename(true)
                .metas(List.of(ExportSheetMeta.builder()
                        .sheetName(sheetName(reportName))
                        .headers(headers)
                        .limit(limit)
                        .listValueSupplier(() -> new ArrayList<>(queryRunner.execute(dataset.getCode(),
                                dataset.getDsl(), dataset.getSpl(), req.getParams(), req.getArgs(), limit)
                                .getRows()))
                        .build()))
                .build());
        return exporter.exportAsync();
    }

    /**
     * 定位报表定义并解析本次执行的数据集：执行与导出共用，避免两条链路口径漂移。
     */
    private ResolvedReport resolveReport(ExecuteReq req) {
        Zssert.checkNonNull(req, "执行请求不能为空");
        Zssert.check(req.getId() != null || StringUtils.hasText(req.getCode()),
                ResultCode.INVALID_PARAMS, "报表 id 与 code 至少传一个");

        ReportDefDTO reportDef = list(ListReq.builder()
                        .id(req.getId())
                        .code(req.getCode())
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(reportDef.getStatus() == EnableEnum.ENABLE,
                ResultCode.INVALID_PARAMS, "报表已停用");

        ReportDef.ReportMode mode = Optional.ofNullable(reportDef.getMode()).orElse(ReportDef.ReportMode.LIST);
        Long datasetId = req.getDatasetId();
        if (datasetId == null) {
            datasetId = reportDef.getDatasetId();
        } else {
            // 大屏组件按自身数据集取数：只允许执行本报表展示配置里引用到的数据集
            Set<Long> referenced = resolveDatasetIds(reportDef.getViewConfig());
            Zssert.check(referenced.contains(datasetId) || datasetId.equals(reportDef.getDatasetId()),
                    ResultCode.INVALID_PARAMS, "数据集未被该报表引用: " + datasetId);
        }
        Zssert.check(datasetId != null && datasetId > 0,
                ResultCode.INVALID_PARAMS,
                mode == ReportDef.ReportMode.SCREEN ? "大屏报表请按组件指定数据集" : "报表未绑定数据集");

        return new ResolvedReport(reportDef, mode, reportDatasetService.requireEnabled(datasetId));
    }

    /** 报表定义与本次执行所用数据集的解析结果 */
    private record ResolvedReport(ReportDefDTO reportDef, ReportDef.ReportMode mode, ReportDataset dataset) {
    }

    /**
     * 导出上限：请求可缩小，不能突破引擎单次执行的行数上限（{@code io.zz.report.spl.max-rows}）。
     */
    private int exportLimit(Integer limitSize) {
        int max = splProperties.getMaxRows();
        int limit = Optional.ofNullable(limitSize).filter(size -> size > 0).orElse(max);
        return Math.min(limit, max);
    }

    /**
     * 结果列 → Excel 表头：显示名优先取展示配置（view_config.columns）的 label，
     * 其次结果集列标签，最后列名；jsonPointer 指向行 Map 的 key。
     */
    static List<ExportSheetMeta.Header> exportHeaders(String viewConfig, List<SplResult.ColumnMeta> columns) {
        Map<String, String> labels = listColumnLabels(viewConfig);
        return columns.stream()
                .map(column -> ExportSheetMeta.Header.builder()
                        .name(Optional.ofNullable(labels.get(column.getName().toLowerCase(Locale.ROOT)))
                                .orElseGet(() -> StringUtils.hasText(column.getLabel())
                                        ? column.getLabel() : column.getName()))
                        .jsonPointer(jsonPointer(column.getName()))
                        .valueType(valueTypeOf(column.getType()))
                        .build())
                .toList();
    }

    /**
     * 列表展示配置里的列显示名：{@code {"columns":[{"field":"amount","label":"金额"}]}}。
     * 解析失败只影响表头显示，不阻断导出。
     */
    static Map<String, String> listColumnLabels(String viewConfig) {
        if (!StringUtils.hasText(viewConfig)) {
            return Map.of();
        }
        Object tree;
        try {
            tree = JsonUtil.toObject(viewConfig, Object.class);
        } catch (RuntimeException e) {
            log.warn("报表展示配置解析失败，导出表头退回结果列名: {}", e.getMessage());
            return Map.of();
        }
        if (!(tree instanceof Map<?, ?> root) || !(root.get("columns") instanceof List<?> columns)) {
            return Map.of();
        }
        Map<String, String> labels = new HashMap<>();
        for (Object item : columns) {
            if (item instanceof Map<?, ?> column
                    && column.get("field") instanceof String field
                    && column.get("label") instanceof String label
                    && StringUtils.hasText(field) && StringUtils.hasText(label)) {
                labels.put(field.toLowerCase(Locale.ROOT), label);
            }
        }
        return labels;
    }

    /** 列名 → JSON Pointer：转义 ~ 与 /，避免列名里的特殊字符取不到值 */
    private static String jsonPointer(String columnName) {
        return "/" + columnName.replace("~", "~0").replace("/", "~1");
    }

    /**
     * JDBC 类型名 → 单元格取值类型：数值列写成数字便于二次计算，
     * 其余（含已被转成 ISO 字符串的日期/时间）按文本，不做二次解析。
     */
    static ExportSheetMeta.ValueType valueTypeOf(String typeName) {
        if (!StringUtils.hasText(typeName)) {
            return ExportSheetMeta.ValueType.STRING;
        }
        String type = typeName.toUpperCase(Locale.ROOT);
        if (type.contains("BIGINT") || type.contains("LONG")) {
            return ExportSheetMeta.ValueType.LONG;
        }
        if (type.contains("INT")) {
            return ExportSheetMeta.ValueType.INTEGER;
        }
        if (type.contains("DECIMAL") || type.contains("NUMERIC") || type.contains("NUMBER")
                || type.contains("DOUBLE") || type.contains("FLOAT") || type.contains("REAL")
                || type.contains("MONEY")) {
            return ExportSheetMeta.ValueType.BIG_DECIMAL;
        }
        return ExportSheetMeta.ValueType.STRING;
    }

    /** Excel Sheet 名：非法字符替换为下划线，超长截断到 31 字符 */
    static String sheetName(String reportName) {
        String name = fileSafeName(reportName);
        if (!StringUtils.hasText(name)) {
            return "报表数据";
        }
        return name.length() > SHEET_NAME_MAX_LENGTH ? name.substring(0, SHEET_NAME_MAX_LENGTH) : name;
    }

    /** 文件名 / Sheet 名通用清洗：替换 Excel 与常见文件系统的非法字符 */
    private static String fileSafeName(String name) {
        return Optional.ofNullable(name).orElse("").replaceAll(ILLEGAL_NAME_CHARS, "_").trim();
    }

    /**
     * 解析展示配置里引用的数据集ID（大屏组件 / 列表列配置统一按 datasetId 字段识别）。
     * 同时承担 JSON 合法性校验：解析失败直接拒绝保存，避免脏配置进库。
     */
    private Set<Long> resolveDatasetIds(String viewConfig) {
        if (!StringUtils.hasText(viewConfig)) {
            return Set.of();
        }
        Object tree;
        try {
            tree = JsonUtil.toObject(viewConfig, Object.class);
        } catch (RuntimeException e) {
            throw ResultCode.INVALID_PARAMS.toException("展示配置不是合法 JSON: " + e.getMessage(), e);
        }
        Set<Long> ids = new HashSet<>();
        collectDatasetIds(tree, ids);
        return ids;
    }

    private void collectDatasetIds(Object node, Set<Long> ids) {
        if (node instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                if ("datasetId".equals(key)) {
                    if (value instanceof Number number) {
                        ids.add(number.longValue());
                    } else if (value instanceof String text && text.chars().allMatch(Character::isDigit)) {
                        ids.add(Long.parseLong(text));
                    }
                } else {
                    collectDatasetIds(value, ids);
                }
            });
        } else if (node instanceof List<?> list) {
            list.forEach(item -> collectDatasetIds(item, ids));
        }
    }

    @Override
    public IPage<ReportDefDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ReportDef> wrapper = req.toQueryWrapper();
        IPage<ReportDef> page = page(PageConverter.toMybatis(req, ReportDef.class), wrapper);
        return page.convert(beanConverter::fromReportDef);
    }

    @Override
    public List<ReportDefDTO> list(ListReq req) {
        QueryWrapper<ReportDef> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<ReportDefDTO> dtos = list(wrapper).stream().map(beanConverter::fromReportDef).toList();
        if (Boolean.TRUE.equals(req.getNeedDatasets())) {
            for (ReportDefDTO dto : dtos) {
                Set<Long> ids = resolveDatasetIds(dto.getViewConfig());
                if (ids.isEmpty()) {
                    dto.setDatasets(List.of());
                } else {
                    dto.setDatasets(reportDatasetService.list(
                            ReportDatasetService.ListReq.builder().ids(ids).limitSize(10000).build()));
                }
            }
        }
        return dtos;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人。
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(ReportDef.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
