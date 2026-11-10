package io.zz.report.def.service.impl;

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
import io.zz.report.engine.SplResult;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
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

        ReportDataset dataset = reportDatasetService.requireEnabled(datasetId);
        SplResult result = queryRunner.execute(dataset.getCode(), dataset.getDsl(), dataset.getSpl(),
                req.getParams(), req.getArgs(), req.getLimitSize());

        return ReportResult.builder()
                .code(reportDef.getCode())
                .name(reportDef.getName())
                .mode(Optional.ofNullable(reportDef.getMode()).orElse(ReportDef.ReportMode.LIST))
                .columns(result.getColumns())
                .rows(result.getRows())
                .rowCount(result.getRowCount())
                .elapsedMillis(result.getElapsedMillis())
                .build();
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
        return list(wrapper).stream().map(beanConverter::fromReportDef).toList();
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人。
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(ReportDef.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
