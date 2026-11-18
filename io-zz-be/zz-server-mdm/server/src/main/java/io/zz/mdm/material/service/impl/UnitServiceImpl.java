package io.zz.mdm.material.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.material.MdmSceneCode;
import io.zz.mdm.material.dao.MaterialMapper;
import io.zz.mdm.material.dao.MaterialUnitConversionMapper;
import io.zz.mdm.material.dao.UnitMapper;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.MaterialUnitConversion;
import io.zz.mdm.material.entity.Unit;
import io.zz.mdm.material.entity.Unit.DimensionEnum;
import io.zz.mdm.material.service.BeanConverter;
import io.zz.mdm.material.service.UnitService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UnitServiceImpl extends ServiceImpl<UnitMapper, Unit> implements UnitService {

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final MaterialMapper materialMapper;
    private final MaterialUnitConversionMapper conversionMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Unit unit = req.getUnit();
        Zssert.checkNonNull(unit, "计量单位不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(unit.getName(), "单位名称不能为空");
        Zssert.check(unit.getDecimalPlaces() == null
                        || (unit.getDecimalPlaces() >= 0 && unit.getDecimalPlaces() <= 6),
                ResultCode.INVALID_PARAMS, "数量小数位必须在 0~6 之间");

        UnitDTO exist = Optional.ofNullable(unit.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (unit.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "计量单位不存在");
        }

        EnableEnum targetStatus = Optional.ofNullable(unit.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        boolean dimensionChanged = exist != null && unit.getDimension() != null
                && unit.getDimension() != exist.getDimension();
        if (exist != null && (targetStatus == EnableEnum.DISABLE || dimensionChanged)) {
            String code = exist.getCode();
            String action = targetStatus == EnableEnum.DISABLE ? "禁用" : "修改量纲";
            Zssert.check(materialMapper.selectCount(Wrappers.<Material>lambdaQuery()
                            .eq(Material::getBaseUnitCode, code)) == 0,
                    ResultCode.INVALID_PARAMS, "单位已被物料设为基础单位，不能{}", action);
            Zssert.check(!referencedByConversion(code),
                    ResultCode.INVALID_PARAMS, "单位已被物料换算行引用，不能{}", action);
        }

        if (exist == null) {
            if (StringUtils.isBlank(unit.getCode())) {
                unit.setCode(seqnoClient.next(MdmSceneCode.UNIT));
            }
            Zssert.check(count(Wrappers.<Unit>lambdaQuery().eq(Unit::getCode, unit.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "单位编码[{}]已存在", unit.getCode());
            if (unit.getDimension() == null) {
                unit.setDimension(DimensionEnum.COUNT);
            }
            if (unit.getDecimalPlaces() == null) {
                unit.setDecimalPlaces(0);
            }
            if (unit.getStatus() == null) {
                unit.setStatus(EnableEnum.ENABLE);
            }
            unit.setCreator(req.getOperator().getOperatorName());
            unit.setCreatorId(req.getOperator().getOperatorId());
            unit.setModifier(req.getOperator().getOperatorName());
            unit.setModifierId(req.getOperator().getOperatorId());
            try {
                save(unit);
            } catch (DuplicateKeyException e) {
                // 并发下「先查后插」拦不住重码，唯一键异常统一翻译成参数错误
                throw ResultCode.INVALID_PARAMS.toException("单位编码[{}]已存在", unit.getCode());
            }
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被当成「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(unit, "id");
            unit.setCode(exist.getCode());
            unit.setModifier(req.getOperator().getOperatorName());
            unit.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(unit);
            }
            // 单位无可置空的业务列，updateNullFields 传任何字段都直接报错，避免 SQL 异常
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                req.getUpdateNullFields().forEach(field ->
                        Zssert.check(false, ResultCode.INVALID_PARAMS, "字段[{}]不允许置空", field));
            }
        }

        UnitDTO upserted = list(ListReq.builder().id(unit.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().unit(upserted).build();
    }

    /**
     * 单位是否被物料换算行引用：换算表不建 tenant_id（从属物料），需经主表做一次租户过滤，
     * 否则其它租户的换算行会造成误判。
     */
    private boolean referencedByConversion(String unitCode) {
        List<Long> materialIds = conversionMapper.selectList(Wrappers.<MaterialUnitConversion>lambdaQuery()
                        .eq(MaterialUnitConversion::getFromUnitCode, unitCode)
                        .last("limit 10000")).stream()
                .map(MaterialUnitConversion::getMaterialId).filter(Objects::nonNull).distinct().toList();
        return !materialIds.isEmpty() && materialMapper.selectCount(Wrappers.<Material>lambdaQuery()
                .in(Material::getId, materialIds)) > 0;
    }

    @Override
    public IPage<UnitDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Unit> wrapper = req.toQueryWrapper();
        return page(PageConverter.toMybatis(req, Unit.class), wrapper).convert(beanConverter::fromUnit);
    }

    @Override
    public List<UnitDTO> list(ListReq req) {
        QueryWrapper<Unit> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream().map(beanConverter::fromUnit).toList();
    }
}
