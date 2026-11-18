package io.zz.mdm.material.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.material.MdmSceneCode;
import io.zz.mdm.material.dao.MaterialAttrMapper;
import io.zz.mdm.material.dao.MaterialAttrValueMapper;
import io.zz.mdm.material.dao.MaterialCategoryAttrMapper;
import io.zz.mdm.material.entity.MaterialAttr;
import io.zz.mdm.material.entity.MaterialAttr.AttrTypeEnum;
import io.zz.mdm.material.entity.MaterialAttrValue;
import io.zz.mdm.material.entity.MaterialCategoryAttr;
import io.zz.mdm.material.service.BeanConverter;
import io.zz.mdm.material.service.MaterialAttrService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialAttrServiceImpl extends ServiceImpl<MaterialAttrMapper, MaterialAttr>
        implements MaterialAttrService {

    /** 允许显式置空的属性（与 md_material_attr 可空列一一对应） */
    private static final Set<String> ATTR_NULLABLE_FIELDS = Set.of("options");

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final MaterialCategoryAttrMapper categoryAttrMapper;
    private final MaterialAttrValueMapper attrValueMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MaterialAttr attr = req.getAttr();
        Zssert.checkNonNull(attr, "属性定义不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(attr.getName(), "属性名称不能为空");

        MaterialAttrDTO exist = Optional.ofNullable(attr.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (attr.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "属性定义不存在");
        }

        // 特性位（是否必填）：基于库中旧值叠加，未传则保持原值
        if (!CollectionUtils.isEmpty(req.getEnableFeatures()) || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(MaterialAttr::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            attr.setFeature(feature);
        }

        // 用「本次请求 + 库中旧值」算出生效类型，避免只改 name 时绕过 SELECT 的候选项校验
        AttrTypeEnum effectiveType = Optional.ofNullable(attr.getType())
                .orElseGet(() -> Optional.ofNullable(exist).map(MaterialAttr::getType).orElse(AttrTypeEnum.INPUT));
        if (effectiveType == AttrTypeEnum.SELECT || effectiveType == AttrTypeEnum.MULTI_SELECT) {
            List<MaterialAttr.Option> options = Optional.ofNullable(attr.getOptions())
                    .orElseGet(() -> Optional.ofNullable(exist).map(MaterialAttr::getOptions).orElse(null));
            Zssert.check(!CollectionUtils.isEmpty(options), ResultCode.INVALID_PARAMS,
                    "SELECT/MULTI_SELECT 属性必须配置选项");
            if (!CollectionUtils.isEmpty(attr.getOptions())) {
                Set<String> values = new HashSet<>();
                attr.getOptions().forEach(option -> {
                    Zssert.checkStringNotEmpty(option.getValue(), ResultCode.INVALID_PARAMS, "候选项 value 不能为空");
                    Zssert.check(values.add(option.getValue()), ResultCode.INVALID_PARAMS,
                            "候选项[{}]重复", option.getValue());
                });
            }
        } else {
            Zssert.check(CollectionUtils.isEmpty(attr.getOptions()), ResultCode.INVALID_PARAMS,
                    "仅 SELECT/MULTI_SELECT 属性支持配置候选项");
            if (attr.getType() != null) {
                // 类型切换成非选项型时清空历史候选项，避免遗留脏数据
                attr.setOptions(List.of());
            }
        }

        EnableEnum targetStatus = Optional.ofNullable(attr.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        if (targetStatus == EnableEnum.DISABLE && exist != null) {
            Zssert.check(categoryAttrMapper.selectCount(Wrappers.<MaterialCategoryAttr>lambdaQuery()
                            .eq(MaterialCategoryAttr::getAttrId, attr.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "属性已绑定到分类，不能禁用");
            Zssert.check(attrValueMapper.selectCount(Wrappers.<MaterialAttrValue>lambdaQuery()
                            .eq(MaterialAttrValue::getAttrId, attr.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "属性已有物料取值，不能禁用");
        }

        if (exist == null) {
            if (StringUtils.isBlank(attr.getCode())) {
                attr.setCode(seqnoClient.next(MdmSceneCode.MATERIAL_ATTR));
            }
            Zssert.check(count(Wrappers.<MaterialAttr>lambdaQuery().eq(MaterialAttr::getCode, attr.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "属性编码[{}]已存在", attr.getCode());
            if (attr.getType() == null) {
                attr.setType(AttrTypeEnum.INPUT);
            }
            // 特性位未传即全关（feature 列默认 0），无需再回填布尔默认值
            if (attr.getPriority() == null) {
                attr.setPriority(0);
            }
            if (attr.getStatus() == null) {
                attr.setStatus(EnableEnum.ENABLE);
            }
            attr.setCreator(req.getOperator().getOperatorName());
            attr.setCreatorId(req.getOperator().getOperatorId());
            attr.setModifier(req.getOperator().getOperatorName());
            attr.setModifierId(req.getOperator().getOperatorId());
            try {
                save(attr);
            } catch (DuplicateKeyException e) {
                // 并发下「先查后插」拦不住重码，唯一键异常统一翻译成参数错误
                throw ResultCode.INVALID_PARAMS.toException("属性编码[{}]已存在", attr.getCode());
            }
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被当成「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(attr, "id");
            attr.setCode(exist.getCode());
            attr.setModifier(req.getOperator().getOperatorName());
            attr.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(attr);
            }
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<MaterialAttr> nullUpdater = Wrappers.<MaterialAttr>update().eq("id", attr.getId());
                req.getUpdateNullFields().forEach(field -> {
                    Zssert.check(ATTR_NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(MaterialAttr.class, field), null);
                });
                update(nullUpdater);
            }
        }

        MaterialAttrDTO upserted = list(ListReq.builder().id(attr.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().attr(upserted).build();
    }

    @Override
    public IPage<MaterialAttrDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MaterialAttr> wrapper = req.toQueryWrapper();
        return page(PageConverter.toMybatis(req, MaterialAttr.class), wrapper)
                .convert(beanConverter::fromAttr);
    }

    @Override
    public List<MaterialAttrDTO> list(ListReq req) {
        QueryWrapper<MaterialAttr> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream().map(beanConverter::fromAttr).toList();
    }
}
