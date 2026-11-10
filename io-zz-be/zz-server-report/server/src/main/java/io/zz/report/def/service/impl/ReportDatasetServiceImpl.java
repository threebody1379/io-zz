package io.zz.report.def.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.report.def.dao.ReportDatasetMapper;
import io.zz.report.def.dsl.ReportDslTranslator;
import io.zz.report.def.entity.ReportDataset;
import io.zz.report.def.service.ReportBeanConverter;
import io.zz.report.def.service.ReportCategoryService;
import io.zz.report.def.service.ReportDatasetService;
import io.zz.report.def.support.ReportQueryRunner;
import io.zz.report.engine.SplResult;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportDatasetServiceImpl extends ServiceImpl<ReportDatasetMapper, ReportDataset>
        implements ReportDatasetService {

    private final ReportBeanConverter beanConverter;
    private final ReportCategoryService reportCategoryService;
    private final ReportDslTranslator dslTranslator;
    private final ReportQueryRunner queryRunner;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ReportDataset dataset = req.getDataset();
        Zssert.checkNonNull(dataset, "数据集不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(dataset.getCode(), "数据集编码不能为空");
        Zssert.checkStringNotEmpty(dataset.getName(), "数据集名称不能为空");

        // 分类：必填且必须引用存在的动态分类（report_category）
        Zssert.checkNonNull(dataset.getCategoryId(), "数据集分类不能为空");
        Zssert.check(reportCategoryService.exists(dataset.getCategoryId()),
                ResultCode.INVALID_PARAMS, "数据集分类不存在");

        if (dataset.getId() == null) {
            Zssert.check(StringUtils.hasText(dataset.getDsl()) || StringUtils.hasText(dataset.getSpl()),
                    ResultCode.INVALID_PARAMS, "查询 DSL 与手写 SPL 至少配置一个");
        }
        if (!StringUtils.hasText(dataset.getDsl())) {
            // 更新时不传 DSL 表示沿用旧值；若改为纯手写 SPL，需要把旧 DSL 显式置空
            dataset.setDsl(null);
            if (dataset.getId() != null && StringUtils.hasText(dataset.getSpl())) {
                List<String> nullFields = new ArrayList<>(
                        Optional.ofNullable(req.getUpdateNullFields()).orElse(List.of()));
                nullFields.add("dsl");
                req.setUpdateNullFields(nullFields.stream().distinct().toList());
            }
        } else {
            // DSL 必须能翻译（表/字段/操作符合法），且必须能定位到数据源（SPL connect）
            Zssert.checkStringNotEmpty(dataset.getDataSource(),
                    "使用查询 DSL 时必须选择数据源");
            dslTranslator.validate(dslTranslator.parse(dataset.getDsl()));
        }
        // 手写 SPL 也用数据源：数据集保存时校验数据源存在，避免执行期才报错
        if (StringUtils.hasText(dataset.getDataSource())) {
            queryRunner.requireDataSource(dataset.getDataSource());
        }

        if (dataset.getId() == null) {
            dataset.setStatus(Optional.ofNullable(dataset.getStatus()).orElse(EnableEnum.ENABLE));
            dataset.setCreator(req.getOperator().getOperatorName());
            dataset.setCreatorId(req.getOperator().getOperatorId());
            dataset.setModifier(req.getOperator().getOperatorName());
            dataset.setModifierId(req.getOperator().getOperatorId());
            save(dataset);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(dataset, "id");
            dataset.setModifier(req.getOperator().getOperatorName());
            dataset.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(dataset);
            }
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<ReportDataset> nullUpdater = Wrappers.<ReportDataset>update()
                        .eq("id", dataset.getId());
                req.getUpdateNullFields().forEach(field -> nullUpdater
                        .set(EntityColumnUtils.columnOf(ReportDataset.class, field), null));
                update(nullUpdater);
            }
        }

        ReportDatasetDTO upserted = list(ListReq.builder().id(dataset.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().dataset(upserted).build();
    }

    @Override
    public SplResult execute(ExecuteReq req) {
        Zssert.checkNonNull(req, "执行请求不能为空");
        Zssert.check(req.getId() != null || StringUtils.hasText(req.getCode()),
                ResultCode.INVALID_PARAMS, "数据集 id 与 code 至少传一个");

        ReportDataset dataset = list(ListReq.builder()
                        .id(req.getId())
                        .code(req.getCode())
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(dataset.getStatus() == EnableEnum.ENABLE,
                ResultCode.INVALID_PARAMS, "数据集已停用");

        return queryRunner.execute(dataset.getCode(), dataset.getDsl(), dataset.getSpl(),
                req.getParams(), req.getArgs(), req.getLimitSize());
    }

    @Override
    public ReportDataset requireEnabled(Long id) {
        ReportDataset dataset = requireById(id);
        Zssert.check(dataset.getStatus() == EnableEnum.ENABLE,
                ResultCode.INVALID_PARAMS, "数据集已停用: " + dataset.getCode());
        return dataset;
    }

    @Override
    public ReportDataset requireById(Long id) {
        Zssert.checkNonNull(id, "数据集不能为空");
        ReportDataset dataset = getById(id);
        Zssert.checkNonNull(dataset, "数据集不存在: " + id);
        return dataset;
    }

    @Override
    public IPage<ReportDatasetDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ReportDataset> wrapper = req.toQueryWrapper();
        IPage<ReportDataset> page = page(PageConverter.toMybatis(req, ReportDataset.class), wrapper);
        return page.convert(beanConverter::fromDataset);
    }

    @Override
    public List<ReportDatasetDTO> list(ListReq req) {
        QueryWrapper<ReportDataset> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream().map(beanConverter::fromDataset).toList();
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(ReportDataset.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
