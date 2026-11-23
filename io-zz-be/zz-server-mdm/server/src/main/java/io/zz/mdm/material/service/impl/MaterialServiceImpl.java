package io.zz.mdm.material.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.material.dao.BrandMapper;
import io.zz.mdm.material.entity.Brand;
import io.zz.mdm.foundation.dao.AttachmentMapper;
import io.zz.mdm.foundation.dao.CategoryMapper;
import io.zz.mdm.foundation.dao.LogMapper;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.mdm.foundation.entity.Log;
import io.zz.mdm.foundation.entity.RefType;
import io.zz.mdm.foundation.dao.AttrMapper;
import io.zz.mdm.material.dao.MaterialAttrValueMapper;
import io.zz.mdm.material.dao.MaterialBarcodeMapper;
import io.zz.mdm.material.dao.MaterialMapper;
import io.zz.mdm.material.dao.MaterialUnitConversionMapper;
import io.zz.mdm.material.dao.SkuMapper;
import io.zz.mdm.material.dao.UnitMapper;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.Material.HazardLevel;
import io.zz.mdm.material.entity.Material.MaterialType;
import io.zz.mdm.material.entity.Sku;
import io.zz.mdm.material.entity.Sku.DeliveryType;
import io.zz.mdm.foundation.entity.Attr;
import io.zz.mdm.foundation.entity.Attr.AttrType;
import io.zz.mdm.foundation.entity.Attr.ValueType;
import io.zz.mdm.material.entity.MaterialAttrValue;
import io.zz.mdm.material.entity.MaterialBarcode;
import io.zz.mdm.material.entity.MaterialBarcode.BarcodeTypeEnum;
import io.zz.mdm.material.entity.MaterialUnitConversion;
import io.zz.mdm.material.entity.Unit;
import io.zz.mdm.material.event.inner.MdmEventCode;
import io.zz.mdm.material.event.inner.payload.MaterialUpsertedPayload;
import io.zz.mdm.material.service.BeanConverter;
import io.zz.mdm.material.service.MaterialService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.BigDecimalUtils;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialServiceImpl extends ServiceImpl<MaterialMapper, Material> implements MaterialService {

    /** 允许显式置空的属性（与 md_material 可空列一一对应，避免把 NOT NULL 列传成 null 触发 SQL 异常） */
    private static final Set<String> MATERIAL_NULLABLE_FIELDS = Set.of(
            "length", "width", "height", "volume", "weight", "categoryId", "brandId", "shelfLifeDays");

    /** 变更历史 diff 时忽略的技术字段 */
    private static final Set<String> DIFF_IGNORED_FIELDS = Set.of(
            "id", "version", "tenantId", "feature", "ext",
            "creatorId", "creator", "createTime", "modifierId", "modifier", "modifyTime", "primaryBarcode");

    private final ApplicationContext applicationContext;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;
    private final SeqnoClient seqnoClient;
    private final CategoryMapper categoryMapper;
    private final BrandMapper brandMapper;
    private final UnitMapper unitMapper;
    private final AttrMapper attrMapper;
    private final MaterialAttrValueMapper attrValueMapper;
    private final MaterialUnitConversionMapper conversionMapper;
    private final SkuMapper skuMapper;
    private final AttachmentMapper attachmentMapper;
    private final MaterialBarcodeMapper barcodeMapper;
    private final LogMapper logMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Material material = req.getMaterial();
        Zssert.checkNonNull(material, "物料不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(material.getName(), "物料名称不能为空");
        Zssert.check(BigDecimalUtils.ge0IfNullToZero(material.getLength()),
                ResultCode.INVALID_PARAMS, "长不能为负数");
        Zssert.check(BigDecimalUtils.ge0IfNullToZero(material.getWidth()),
                ResultCode.INVALID_PARAMS, "宽不能为负数");
        Zssert.check(BigDecimalUtils.ge0IfNullToZero(material.getHeight()),
                ResultCode.INVALID_PARAMS, "高不能为负数");
        Zssert.check(BigDecimalUtils.ge0IfNullToZero(material.getVolume()),
                ResultCode.INVALID_PARAMS, "体积不能为负数");
        Zssert.check(BigDecimalUtils.ge0IfNullToZero(material.getWeight()),
                ResultCode.INVALID_PARAMS, "重量不能为负数");
        Zssert.check(material.getShelfLifeDays() == null || material.getShelfLifeDays() >= 0,
                ResultCode.INVALID_PARAMS, "保质期不能为负数");

        // 旧值默认只查主表；子表在「需要比对存量属性值」或「可能产生变更」时按需装配
        MaterialDTO exist = material.getId() == null ? null
                : list(ListReq.builder().id(material.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(material.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "物料不存在");

        // 特性位（批次管理 / 效期管理）：基于库中旧值叠加，未传则保持原值
        if (!CollectionUtils.isEmpty(req.getEnableFeatures()) || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Material::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            material.setFeature(feature);
        }

        // 分类：存在且启用；显式置空 categoryId 时按「无分类」处理
        boolean clearingCategory = req.getUpdateNullFields() != null
                && req.getUpdateNullFields().contains("categoryId");
        Long effectiveCategoryId = clearingCategory ? null : Optional.ofNullable(material.getCategoryId())
                .orElseGet(() -> Optional.ofNullable(exist).map(Material::getCategoryId).orElse(null));
        Category category = null;
        if (effectiveCategoryId != null) {
            category = categoryMapper.selectById(effectiveCategoryId);
            Zssert.checkNonNull(category, ResultCode.INVALID_PARAMS, "物料分类不存在");
            Zssert.check(category.getType() == CategoryType.MATERIAL,
                    ResultCode.INVALID_PARAMS, "物料分类不存在");
            Zssert.check(category.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "物料分类[{}]已禁用", category.getName());
        }

        // 品牌：显式置空时跳过校验；传入品牌须存在且启用（更新未传时沿用库中值，不重复校验）
        boolean clearingBrand = req.getUpdateNullFields() != null
                && req.getUpdateNullFields().contains("brandId");
        if (!clearingBrand && material.getBrandId() != null) {
            Brand brand = brandMapper.selectById(material.getBrandId());
            Zssert.checkNonNull(brand, ResultCode.INVALID_PARAMS, "品牌不存在");
            Zssert.check(brand.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "品牌[{}]已禁用", brand.getCode());
        }

        // 基础单位：存在且启用
        String baseUnitCode = Optional.ofNullable(material.getBaseUnitCode())
                .filter(StringUtils::isNotBlank)
                .orElseGet(() -> Optional.ofNullable(exist).map(Material::getBaseUnitCode).orElse(null));
        Unit baseUnit = null;
        if (StringUtils.isNotBlank(baseUnitCode)) {
            baseUnit = unitMapper.selectOne(Wrappers.<Unit>lambdaQuery()
                    .eq(Unit::getCode, baseUnitCode).last("limit 1"));
            Zssert.checkNonNull(baseUnit, ResultCode.INVALID_PARAMS, "基础计量单位不存在");
            Zssert.check(baseUnit.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "基础计量单位[{}]已禁用", baseUnitCode);
        }

        // 基础单位变更保护：换算行的目标单位恒等于基础单位，已有换算行时只有本次请求显式清空换算才允许改
        boolean baseUnitChanged = exist != null && StringUtils.isNotBlank(material.getBaseUnitCode())
                && !Objects.equals(material.getBaseUnitCode(), exist.getBaseUnitCode());
        boolean clearingConversions = req.getUnitConversions() != null
                && CollectionUtils.isEmpty(req.getUnitConversions());
        if (baseUnitChanged && !clearingConversions
                && conversionMapper.selectCount(Wrappers.<MaterialUnitConversion>lambdaQuery()
                .eq(MaterialUnitConversion::getMaterialId, material.getId())) > 0) {
            Zssert.check(false, ResultCode.INVALID_PARAMS, "物料已有单位换算，请先清空换算再修改基础计量单位");
        }

        // 效期一致性：开启效期管理（feature 位）必须有保质期；请求未覆盖时沿用库中值
        boolean expiryManaged = Optional.ofNullable(material.getFeature())
                .map(Material.Feature.EXPIRY_MANAGED::isEnabled)
                .orElseGet(() -> exist != null && Material.Feature.EXPIRY_MANAGED.isEnabled(exist.getFeature()));
        Integer shelfLifeDays = Optional.ofNullable(material.getShelfLifeDays())
                .orElseGet(() -> Optional.ofNullable(exist).map(Material::getShelfLifeDays).orElse(null));
        Zssert.check(!expiryManaged || shelfLifeDays != null,
                ResultCode.INVALID_PARAMS, "开启效期管理时必须填写保质期（天）");

        // 属性均为全局可用：提交 attrValues 时校验提交值，未提交时用存量值做校正
        Map<Long, AttrScope> attrScope = resolveAttrScope();
        // 存量取值只在「未提交 attrValues 且租户存在属性定义」时按需读取，未用属性的租户零额外查询
        List<MaterialAttrValue> existAttrValues = req.getAttrValues() != null || exist == null || attrScope.isEmpty()
                ? List.of()
                : attrValueMapper.selectList(Wrappers.<MaterialAttrValue>lambdaQuery()
                .eq(MaterialAttrValue::getMaterialId, material.getId())
                .last("limit 10000"));
        // 已删除属性定义时存量取值越界；这种删除也算聚合变更，需要走乐观锁
        List<Long> outOfScopeAttrValueIds = existAttrValues.stream()
                .filter(value -> !attrScope.containsKey(value.getAttrId()))
                .map(MaterialAttrValue::getId)
                .filter(Objects::nonNull)
                .toList();

        // 本次请求是否带子表诉求（含越界清理）：决定聚合乐观锁是否抢占
        boolean childPayload = req.getBarcodes() != null || req.getAttrValues() != null
                || req.getUnitConversions() != null || req.getAttachments() != null
                || !CollectionUtils.isEmpty(req.getUpdateNullFields())
                || !outOfScopeAttrValueIds.isEmpty();

        // 旧快照只保留主表数据：子表由各自的保存方法在读取旧行时回填，不额外预查
        MaterialDTO before = exist;

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(material.getCode())) {
                material.setCode(seqnoClient.next(Material.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Material>lambdaQuery().eq(Material::getCode, material.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "物料编码[{}]已存在", material.getCode());
            if (material.getMaterialType() == null) {
                material.setMaterialType(MaterialType.FG);
            }
            if (material.getStatus() == null) {
                material.setStatus(EnableEnum.ENABLE);
            }
            // 特性位未传即全关（feature 列默认 0），无需再回填布尔默认值
            // hazard_level 列 NOT NULL，枚举没有空常量：不回填会落空串，回读时无法反序列化
            if (material.getHazardLevel() == null) {
                material.setHazardLevel(HazardLevel.NON_HAZARDOUS);
            }
            material.setVersion(null);
            material.setCreator(req.getOperator().getOperatorName());
            material.setCreatorId(req.getOperator().getOperatorId());
            material.setModifier(req.getOperator().getOperatorName());
            material.setModifierId(req.getOperator().getOperatorId());
            try {
                save(material);
            } catch (DuplicateKeyException e) {
                // 并发下「先查后插」拦不住重码，唯一键异常统一翻译成参数错误
                throw ResultCode.INVALID_PARAMS.toException("物料编码[{}]已存在", material.getCode());
            }
            isChanged = true;
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被视为「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(material, "id", "version");
            // 聚合乐观锁：主表字段或任一子表有变更诉求时，先用请求携带的版本抢占一次版本号，
            // 抢占失败说明别人先改了（含只改子表的场景），避免全量覆盖把别人的改动冲掉
            if (nonNullContent || childPayload) {
                Zssert.checkNonNull(material.getVersion(), ResultCode.INVALID_PARAMS,
                        "更新物料必须携带 version（列表/详情返回的乐观锁版本号）");
                boolean locked = update(Wrappers.<Material>lambdaUpdate()
                        .eq(Material::getId, material.getId())
                        .eq(Material::getVersion, material.getVersion())
                        .set(Material::getVersion, material.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "物料已被他人修改，请刷新后重试");
            }
            material.setVersion(null);
            // 编码租户内唯一且创建后不可变
            material.setCode(exist.getCode());
            material.setModifier(req.getOperator().getOperatorName());
            material.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(material);
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Material> nullUpdater = Wrappers.<Material>update().eq("id", material.getId());
                req.getUpdateNullFields().forEach(field -> {
                    Zssert.check(MATERIAL_NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Material.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        // 物料类型变更时同步 SKU 冗余列，避免 SKU 筛选结果与物料实际类型不一致
        if (exist != null && material.getMaterialType() != null
                && material.getMaterialType() != exist.getMaterialType()) {
            syncSkuMaterialType(material.getId(), material.getMaterialType(), req.getOperator());
        }

        // 子表整体维护：传 null 不改动，传空列表清空；任一侧有增删改都算「实际变更」。
        // 换算先落库，条码单位校验要用到刚写入的换算行。
        // 每个子域自己留下「提交值」与「旧行」，回查时不再为快照重新装配子表。
        List<MaterialUnitConversion> afterConversions = null;
        if (req.getUnitConversions() != null) {
            boolean changed = saveUnitConversions(material.getId(), req.getUnitConversions(),
                    req.getOperator(), baseUnit, before);
            afterConversions = changed || before == null ? req.getUnitConversions() : before.getUnitConversions();
            isChanged = changed || isChanged;
        }
        List<MaterialBarcode> afterBarcodes = null;
        if (req.getBarcodes() != null) {
            boolean changed = saveBarcodes(material.getId(), req.getBarcodes(), req.getOperator(), baseUnitCode, before);
            afterBarcodes = changed || before == null ? req.getBarcodes() : before.getBarcodes();
            isChanged = changed || isChanged;
        }
        List<MaterialAttrValue> afterAttrValues = null;
        if (req.getAttrValues() != null) {
            boolean changed = saveAttrValues(material.getId(), attrScope, req.getAttrValues(), req.getOperator(), before);
            afterAttrValues = changed || before == null ? req.getAttrValues() : before.getAttrValues();
            isChanged = changed || isChanged;
        } else {
            // 未提交属性值时不覆盖用户数据，只清理越界行并按属性定义校验必填（ADR-0003 §4）
            if (before != null) {
                before.setAttrValues(existAttrValues);
            }
            boolean removed = reconcileAttrValues(attrScope, existAttrValues, outOfScopeAttrValueIds);
            afterAttrValues = existAttrValues.stream()
                    .filter(value -> !outOfScopeAttrValueIds.contains(value.getId())).toList();
            isChanged = removed || isChanged;
        }
        List<Attachment> afterAttachments = null;
        if (req.getAttachments() != null) {
            boolean changed = saveAttachments(material.getId(), req.getAttachments(), req.getOperator(), before);
            afterAttachments = changed || before == null ? req.getAttachments() : before.getAttachments();
            isChanged = changed || isChanged;
        }

        // 回查只查主表；子表快照用各子域刚处理过的数据组装，不再为返回体额外装配
        MaterialDTO upserted = list(ListReq.builder().id(material.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            upserted.setUnitConversions(afterConversions);
            upserted.setBarcodes(afterBarcodes);
            upserted.setAttrValues(afterAttrValues);
            upserted.setAttachments(afterAttachments);
            if (afterBarcodes != null) {
                upserted.setPrimaryBarcode(afterBarcodes.stream()
                        .filter(barcode -> Boolean.TRUE.equals(barcode.getIsPrimary()))
                        .map(MaterialBarcode::getCode).findFirst().orElse(null));
            }
            saveLog(before, upserted, req.getOperator());
            eventProducer.send(MdmEventCode.MATERIAL_UPSERTED,
                    MaterialUpsertedPayload.builder().newValue(upserted).oldValue(before).build());
        }
        return UpsertDTO.builder().material(upserted).build();
    }

    /**
     * 物料类型变更时同步其全部 SKU：刷新冗余的 material_type；
     * 履约方式不在新类型允许集合内的重置为缺省；切到实物时清空交付物编码。
     * 同步推进 SKU 版本号，避免与 SKU 侧乐观锁冲突。
     */
    private void syncSkuMaterialType(Long materialId, MaterialType newType, WebOperator operator) {
        List<Sku> skus = skuMapper.selectList(Wrappers.<Sku>lambdaQuery()
                .eq(Sku::getMaterialId, materialId).last("limit 10000"));
        if (skus.isEmpty()) {
            return;
        }
        List<DeliveryType> allowed = Sku.defaultDeliveryTypes(newType);
        skus.forEach(sku -> {
            List<DeliveryType> methods = sku.getDeliveryMethods();
            boolean needReset = methods == null || methods.isEmpty() || !allowed.containsAll(methods);
            sku.setMaterialType(newType);
            if (needReset) {
                sku.setDeliveryMethods(allowed);
            }
            if (!newType.isVirtual() && StringUtils.isNotBlank(sku.getDeliverCode())) {
                sku.setDeliverCode(null);
            }
            sku.setVersion((sku.getVersion() == null ? 0 : sku.getVersion()) + 1);
            sku.setModifier(operator.getOperatorName());
            sku.setModifierId(operator.getOperatorId());
            skuMapper.updateById(sku);
        });
    }

    /** 变更历史：人类可读摘要 + 前后快照；ignore 技术字段，子表键（barcodes 等）差异也会被记录 */
    private void saveLog(MaterialDTO before, MaterialDTO after, WebOperator operator) {
        String summary;
        if (before == null) {
            summary = "创建物料";
        } else {
            Map<?, ?> oldMap = JsonUtil.convert(before, Map.class);
            Map<?, ?> newMap = JsonUtil.convert(after, Map.class);
            String changed = newMap.keySet().stream()
                    .map(String::valueOf)
                    .filter(field -> !DIFF_IGNORED_FIELDS.contains(field))
                    .filter(field -> !Objects.equals(oldMap.get(field), newMap.get(field)))
                    .sorted()
                    .collect(Collectors.joining("、"));
            summary = changed.isEmpty() ? "更新物料" : "更新字段：" + changed;
        }
        logMapper.insert(Log.builder()
                .refType(RefType.MATERIAL)
                .refId(after.getId())
                .action(before == null ? "CREATE" : "UPDATE")
                .summary(summary)
                .oldValue(before == null ? null : JsonUtil.toJsonString(before))
                .newValue(JsonUtil.toJsonString(after))
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .build());
    }

    /**
     * 条码全量覆盖：同物料内编码不重复、最多一条主条码；租户内跨物料唯一由 uk(tenant_id, code) 兜底。
     * 条码单位必须能折算到基础单位（等于基础单位，或已配置该辅助单位的换算），扫码后才能算出数量。
     */
    private boolean saveBarcodes(Long materialId, List<MaterialBarcode> barcodes,
                                 WebOperator operator, String baseUnitCode, MaterialDTO before) {
        List<MaterialBarcode> existing = barcodeMapper.selectList(Wrappers.<MaterialBarcode>lambdaQuery()
                .eq(MaterialBarcode::getMaterialId, materialId).last("limit 10000"));
        // 旧行就地回填快照：不额外查询，变更历史与事件 oldValue 用
        if (before != null) {
            before.setBarcodes(existing);
        }
        Map<Long, MaterialBarcode> existingById = existing.stream()
                .collect(Collectors.toMap(MaterialBarcode::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = barcodes.stream().map(MaterialBarcode::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(MaterialBarcode::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        Set<String> codes = new HashSet<>();
        long primaryCount = barcodes.stream().filter(b -> Boolean.TRUE.equals(b.getIsPrimary())).count();
        Zssert.check(primaryCount <= 1, ResultCode.INVALID_PARAMS, "一个物料最多只能有一条主条码");
        for (MaterialBarcode barcode : barcodes) {
            Zssert.checkStringNotEmpty(barcode.getCode(), ResultCode.INVALID_PARAMS, "条码值不能为空");
            Zssert.check(barcode.getCode().length() <= 64, ResultCode.INVALID_PARAMS, "条码值不能超过 64 字符");
            Zssert.check(codes.add(barcode.getCode()), ResultCode.INVALID_PARAMS,
                    "同一物料条码[{}]重复", barcode.getCode());
            if (barcode.getType() == null) {
                barcode.setType(BarcodeTypeEnum.INTERNAL);
            }
            // 主条码落库为 feature 位：条码行全量覆盖，未标记时清除该位
            barcode.setFeature(BitMask.toggle(null, MaterialBarcode.Feature.PRIMARY,
                    Boolean.TRUE.equals(barcode.getIsPrimary())));
            // 未指定时默认基础单位；指定了就必须是基础单位或已配置换算的辅助单位
            String unitCode = StringUtils.isNotBlank(barcode.getUnitCode())
                    ? barcode.getUnitCode() : baseUnitCode;
            Zssert.checkStringNotEmpty(unitCode, ResultCode.INVALID_PARAMS,
                    "条码[{}]必须指定计量单位（物料未设置基础单位）", barcode.getCode());
            if (!Objects.equals(unitCode, baseUnitCode)) {
                Zssert.checkStringNotEmpty(baseUnitCode, ResultCode.INVALID_PARAMS,
                        "物料未设置基础单位，条码[{}]不能指定单位", barcode.getCode());
                Zssert.check(conversionMapper.selectCount(Wrappers.<MaterialUnitConversion>lambdaQuery()
                                .eq(MaterialUnitConversion::getMaterialId, materialId)
                                .eq(MaterialUnitConversion::getFromUnitCode, unitCode)) > 0,
                        ResultCode.INVALID_PARAMS,
                        "条码[{}]的单位[{}]与基础单位[{}]不一致，且未配置换算",
                        barcode.getCode(), unitCode, baseUnitCode);
            }
            barcode.setUnitCode(unitCode);
            Zssert.check(barcodeMapper.selectCount(Wrappers.<MaterialBarcode>lambdaQuery()
                            .eq(MaterialBarcode::getCode, barcode.getCode())
                            .ne(MaterialBarcode::getMaterialId, materialId)) == 0,
                    ResultCode.INVALID_PARAMS, "条码[{}]已被其它物料使用", barcode.getCode());
        }

        boolean changed = !toDelete.isEmpty();
        if (changed) {
            barcodeMapper.deleteBatchIds(toDelete);
        }
        List<MaterialBarcode> inserts = new ArrayList<>();
        List<MaterialBarcode> updates = new ArrayList<>();
        for (MaterialBarcode barcode : barcodes) {
            if (barcode.getId() == null) {
                inserts.add(barcode.toBuilder()
                        .materialId(materialId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(barcode.getId()),
                        ResultCode.INVALID_PARAMS, "条码不属于当前物料");
                updates.add(barcode.toBuilder()
                        .materialId(materialId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (!inserts.isEmpty() || !updates.isEmpty()) {
            changed = true;
            try {
                if (!inserts.isEmpty()) {
                    barcodeMapper.insert(inserts);
                }
                if (!updates.isEmpty()) {
                    barcodeMapper.updateById(updates);
                }
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("条码已被其它物料使用");
            }
        }
        return changed;
    }

    /**
     * 属性值全量覆盖：提交列表即最终取值集合。
     * 校验顺序：适用范围内 → 属性启用 → 类型与候选项 → 必填。
     */
    private boolean saveAttrValues(Long materialId, Map<Long, AttrScope> scope,
                                   List<MaterialAttrValue> values, WebOperator operator, MaterialDTO before) {
        validateAttrValues(scope, values);

        List<MaterialAttrValue> existing = attrValueMapper.selectList(Wrappers.<MaterialAttrValue>lambdaQuery()
                .eq(MaterialAttrValue::getMaterialId, materialId).last("limit 10000"));
        // 旧行就地回填快照：不额外查询，变更历史与事件 oldValue 用
        if (before != null) {
            before.setAttrValues(existing);
        }
        Map<Long, MaterialAttrValue> existingById = existing.stream()
                .collect(Collectors.toMap(MaterialAttrValue::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = values.stream().map(MaterialAttrValue::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(MaterialAttrValue::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        boolean changed = !toDelete.isEmpty();
        if (changed) {
            attrValueMapper.deleteBatchIds(toDelete);
        }

        Set<Long> seenAttrIds = new HashSet<>();
        List<MaterialAttrValue> inserts = new ArrayList<>();
        List<MaterialAttrValue> updates = new ArrayList<>();
        for (MaterialAttrValue value : values) {
            Zssert.checkNonNull(value.getAttrId(), ResultCode.INVALID_PARAMS, "属性ID不能为空");
            Zssert.check(seenAttrIds.add(value.getAttrId()), ResultCode.INVALID_PARAMS,
                    "属性[{}]重复", value.getAttrId());
            Attr attr = attrMapper.selectById(value.getAttrId());
            Zssert.checkNonNull(attr, ResultCode.INVALID_PARAMS, "属性定义不存在");
            Zssert.check(attr.getType() == AttrType.MATERIAL, ResultCode.INVALID_PARAMS, "属性类型不匹配");

            if (value.getId() == null) {
                inserts.add(value.toBuilder()
                        .materialId(materialId)
                        .attrCode(attr.getCode())
                        .attrName(attr.getName())
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(value.getId()),
                        ResultCode.INVALID_PARAMS, "属性值不属于当前物料");
                updates.add(value.toBuilder()
                        .materialId(materialId)
                        .attrCode(attr.getCode())
                        .attrName(attr.getName())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (!inserts.isEmpty() || !updates.isEmpty()) {
            changed = true;
            if (!inserts.isEmpty()) {
                attrValueMapper.insert(inserts);
            }
            if (!updates.isEmpty()) {
                attrValueMapper.updateById(updates);
            }
        }
        return changed;
    }

    /** 属性取值校验：适用范围内 → 属性启用 → 类型与候选项 → 必填 */
    private void validateAttrValues(Map<Long, AttrScope> scope, List<MaterialAttrValue> values) {
        Set<Long> submitted = new HashSet<>();
        for (MaterialAttrValue value : values) {
            Zssert.checkNonNull(value.getAttrId(), ResultCode.INVALID_PARAMS, "属性ID不能为空");
            AttrScope item = scope.get(value.getAttrId());
            if (item == null) {
                Attr attr = attrMapper.selectById(value.getAttrId());
                Zssert.checkNonNull(attr, ResultCode.INVALID_PARAMS, "属性定义不存在");
                Zssert.check(attr.getType() == AttrType.MATERIAL, ResultCode.INVALID_PARAMS,
                        "属性[{}]类型不匹配", attr.getCode());
                Zssert.check(false, ResultCode.INVALID_PARAMS,
                        "属性[{}]不适用于当前物料", attr.getCode());
            }
            Zssert.check(item.attr().getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "属性[{}]已禁用", item.attr().getCode());
            validateAttrContent(item.attr(), value.getAttrValue());
            if (StringUtils.isNotBlank(value.getAttrValue())) {
                submitted.add(value.getAttrId());
            }
        }
        validateRequiredAttrs(scope, submitted);
    }

    /**
     * 未提交 attrValues 时的聚合校正：属性定义被删除后，存量取值不再合法，直接清理；
     * 必填仍按属性定义校验。
     * 只删越界行、不重写有效值，避免普通编辑被历史脏数据整体卡死。
     */
    private boolean reconcileAttrValues(Map<Long, AttrScope> scope, List<MaterialAttrValue> existing,
                                        List<Long> toDelete) {
        if (!toDelete.isEmpty()) {
            attrValueMapper.deleteBatchIds(toDelete);
        }
        Set<Long> submitted = existing.stream()
                .filter(value -> !toDelete.contains(value.getId()))
                .filter(value -> StringUtils.isNotBlank(value.getAttrValue()))
                .map(MaterialAttrValue::getAttrId)
                .collect(Collectors.toSet());
        validateRequiredAttrs(scope, submitted);
        return !toDelete.isEmpty();
    }

    /** 必填校验：与「提交值来自请求还是库」解耦，全量覆盖与存量校正共用 */
    private void validateRequiredAttrs(Map<Long, AttrScope> scope, Set<Long> submitted) {
        scope.forEach((attrId, item) -> {
            if (!item.required() || item.attr().getStatus() != EnableEnum.ENABLE
                    || submitted.contains(attrId)) {
                return;
            }
            Zssert.check(false, ResultCode.INVALID_PARAMS, "属性[{}]必填", item.attr().getName());
        });
    }

    /**
     * 解析可用属性集合（attrId → 生效必填）：分类不再绑定属性，所有启用的属性定义全局可用。
     */
    private Map<Long, AttrScope> resolveAttrScope() {
        return attrMapper.selectList(Wrappers.<Attr>lambdaQuery()
                        .eq(Attr::getType, AttrType.MATERIAL)
                        .last("limit 10000")).stream()
                .collect(Collectors.toMap(Attr::getId,
                        attr -> new AttrScope(attr, Boolean.TRUE.equals(attr.getIsRequired())),
                        (a, b) -> a));
    }

    /** 按属性类型校验取值：SELECT 命中候选项、MULTI_SELECT 为候选项数组、NUMBER / DATE 可解析、长度不超列宽 */
    private void validateAttrContent(Attr attr, String rawValue) {
        if (StringUtils.isBlank(rawValue)) {
            return;
        }
        Zssert.check(rawValue.length() <= 2048, ResultCode.INVALID_PARAMS,
                "属性[{}]取值不能超过 2048 字符", attr.getCode());
        ValueType type = Optional.ofNullable(attr.getValueType()).orElse(ValueType.INPUT);
        Set<String> options = Optional.ofNullable(attr.getOptions()).orElseGet(List::of).stream()
                .map(Attr.Option::getValue).collect(Collectors.toSet());
        switch (type) {
            case SELECT -> Zssert.check(options.contains(rawValue), ResultCode.INVALID_PARAMS,
                    "属性[{}]取值[{}]不在候选项内", attr.getCode(), rawValue);
            case MULTI_SELECT -> {
                String[] selected = parseMultiSelect(attr, rawValue);
                for (String item : selected) {
                    Zssert.check(options.contains(item), ResultCode.INVALID_PARAMS,
                            "属性[{}]候选项[{}]不存在", attr.getCode(), item);
                }
            }
            case NUMBER -> {
                try {
                    new BigDecimal(rawValue);
                } catch (NumberFormatException e) {
                    Zssert.check(false, ResultCode.INVALID_PARAMS, "属性[{}]必须是数值", attr.getCode());
                }
            }
            case DATE -> {
                try {
                    LocalDate.parse(rawValue);
                } catch (DateTimeParseException e) {
                    Zssert.check(false, ResultCode.INVALID_PARAMS, "属性[{}]必须是 yyyy-MM-dd 日期", attr.getCode());
                }
            }
            default -> {
                // INPUT 不限格式
            }
        }
    }

    private String[] parseMultiSelect(Attr attr, String rawValue) {
        try {
            String[] selected = JsonUtil.toObject(rawValue, String[].class);
            Zssert.check(selected != null, ResultCode.INVALID_PARAMS,
                    "属性[{}]多选值必须是 JSON 数组", attr.getCode());
            return selected;
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("属性[{}]多选值必须是 JSON 数组", attr.getCode());
        }
    }

    /** 单位换算全量覆盖：1 fromUnitCode = factor 基础单位，量与基础单位量纲必须一致 */
    private boolean saveUnitConversions(Long materialId, List<MaterialUnitConversion> conversions,
                                        WebOperator operator, Unit baseUnit, MaterialDTO before) {
        if (!conversions.isEmpty()) {
            Zssert.checkNonNull(baseUnit, ResultCode.INVALID_PARAMS, "设置单位换算前必须先设置基础计量单位");
        }
        List<MaterialUnitConversion> existing = conversionMapper.selectList(
                Wrappers.<MaterialUnitConversion>lambdaQuery()
                        .eq(MaterialUnitConversion::getMaterialId, materialId).last("limit 10000"));
        // 旧行就地回填快照：不额外查询，变更历史与事件 oldValue 用
        if (before != null) {
            before.setUnitConversions(existing);
        }
        Map<Long, MaterialUnitConversion> existingById = existing.stream()
                .collect(Collectors.toMap(MaterialUnitConversion::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = conversions.stream().map(MaterialUnitConversion::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(MaterialUnitConversion::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        Set<String> seen = new HashSet<>();
        List<MaterialUnitConversion> inserts = new ArrayList<>();
        List<MaterialUnitConversion> updates = new ArrayList<>();
        for (MaterialUnitConversion conversion : conversions) {
            Zssert.checkStringNotEmpty(conversion.getFromUnitCode(), "辅助单位编码不能为空");
            Zssert.check(!Objects.equals(conversion.getFromUnitCode(), baseUnit.getCode()),
                    ResultCode.INVALID_PARAMS, "辅助单位不能与基础单位相同");
            Zssert.check(BigDecimalUtils.gt0IfNullToZero(conversion.getFactor()),
                    ResultCode.INVALID_PARAMS, "换算系数必须大于 0");
            Zssert.check(seen.add(conversion.getFromUnitCode()),
                    ResultCode.INVALID_PARAMS, "同一物料的辅助单位[{}]重复", conversion.getFromUnitCode());
            Unit fromUnit = unitMapper.selectOne(Wrappers.<Unit>lambdaQuery()
                    .eq(Unit::getCode, conversion.getFromUnitCode()).last("limit 1"));
            Zssert.checkNonNull(fromUnit, ResultCode.INVALID_PARAMS,
                    "辅助单位[{}]不存在", conversion.getFromUnitCode());
            Zssert.check(fromUnit.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "辅助单位[{}]已禁用", conversion.getFromUnitCode());
            Zssert.check(fromUnit.getDimension() == baseUnit.getDimension(),
                    ResultCode.INVALID_PARAMS, "辅助单位[{}]与基础单位量纲不一致，不能换算",
                    conversion.getFromUnitCode());

            if (conversion.getId() == null) {
                Zssert.check(conversionMapper.selectCount(Wrappers.<MaterialUnitConversion>lambdaQuery()
                                .eq(MaterialUnitConversion::getMaterialId, materialId)
                                .eq(MaterialUnitConversion::getFromUnitCode, conversion.getFromUnitCode())) == 0,
                        ResultCode.INVALID_PARAMS, "该物料的辅助单位[{}]换算已存在", conversion.getFromUnitCode());
                inserts.add(conversion.toBuilder()
                        .materialId(materialId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(conversion.getId()),
                        ResultCode.INVALID_PARAMS, "换算行不属于当前物料");
                updates.add(conversion.toBuilder()
                        .materialId(materialId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (toDelete.isEmpty() && inserts.isEmpty() && updates.isEmpty()) {
            return false;
        }
        if (!toDelete.isEmpty()) {
            conversionMapper.deleteBatchIds(toDelete);
        }
        if (!inserts.isEmpty()) {
            conversionMapper.insert(inserts);
        }
        if (!updates.isEmpty()) {
            conversionMapper.updateById(updates);
        }
        return true;
    }

    /** 附件全量覆盖：缺失的旧附件物理删除；fileType / priority 有默认值 */
    private boolean saveAttachments(Long materialId, List<Attachment> attachments, WebOperator operator,
                                    MaterialDTO before) {
        List<Attachment> existing = attachmentMapper.selectList(
                Wrappers.<Attachment>lambdaQuery()
                        .eq(Attachment::getRefType, RefType.MATERIAL)
                        .eq(Attachment::getRefId, materialId).last("limit 10000"));
        // 旧行就地回填快照：不额外查询，变更历史与事件 oldValue 用
        if (before != null) {
            before.setAttachments(existing);
        }
        Map<Long, Attachment> existingById = existing.stream()
                .collect(Collectors.toMap(Attachment::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = attachments.stream().map(Attachment::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(Attachment::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        List<Attachment> inserts = new ArrayList<>();
        List<Attachment> updates = new ArrayList<>();
        for (Attachment attachment : attachments) {
            Zssert.checkStringNotEmpty(attachment.getName(), "附件名称不能为空");
            Zssert.checkStringNotEmpty(attachment.getUrl(), "附件地址不能为空");
            Zssert.check(attachment.getName().length() <= 255, ResultCode.INVALID_PARAMS, "附件名称不能超过 255 字符");
            Zssert.check(attachment.getUrl().length() <= 512, ResultCode.INVALID_PARAMS, "附件地址不能超过 512 字符");
            if (attachment.getFileType() == null) {
                attachment.setFileType(FileTypeEnum.IMAGE);
            }
            if (attachment.getPriority() == null) {
                attachment.setPriority(0);
            }
            if (attachment.getId() == null) {
                inserts.add(attachment.toBuilder()
                        .refType(RefType.MATERIAL)
                        .refId(materialId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(attachment.getId()),
                        ResultCode.INVALID_PARAMS, "附件不属于当前物料");
                updates.add(attachment.toBuilder()
                        .refType(RefType.MATERIAL)
                        .refId(materialId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (toDelete.isEmpty() && inserts.isEmpty() && updates.isEmpty()) {
            return false;
        }
        if (!toDelete.isEmpty()) {
            attachmentMapper.deleteBatchIds(toDelete);
        }
        if (!inserts.isEmpty()) {
            attachmentMapper.insert(inserts);
        }
        if (!updates.isEmpty()) {
            attachmentMapper.updateById(updates);
        }
        return true;
    }

    /**
     * 扫码解析：条码 → 物料 + 条码单位 + 折算系数 + 折算成基础单位的数量（仅启用物料可解析）。
     * 条码表自带 tenant_id，查询天然受租户隔离；停用物料显式拒绝，避免下游把停用主数据当可售/可入库。
     */
    @Override
    public ResolveBarcodeDTO resolveBarcode(ResolveBarcodeReq req) {
        Zssert.checkStringNotEmpty(req.getBarcode(), ResultCode.INVALID_PARAMS, "条码不能为空");
        MaterialBarcode barcode = barcodeMapper.selectList(Wrappers.<MaterialBarcode>lambdaQuery()
                        .eq(MaterialBarcode::getCode, req.getBarcode().trim())
                        .last("limit 1")).stream().findFirst().orElse(null);
        Zssert.checkNonNull(barcode, ResultCode.ENTITY_NOT_FOUND, "条码[{}]未维护", req.getBarcode());

        MaterialDTO material = list(ListReq.builder().id(barcode.getMaterialId()).build()).stream()
                .findFirst().orElse(null);
        Zssert.checkNonNull(material, ResultCode.ENTITY_NOT_FOUND, "条码所属物料不存在");
        Zssert.check(material.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS,
                "物料[{}]已禁用，不能扫码使用", material.getCode());

        String baseUnitCode = material.getBaseUnitCode();
        Zssert.checkStringNotEmpty(baseUnitCode, ResultCode.INVALID_PARAMS,
                "物料[{}]未设置基础计量单位", material.getCode());
        String unitCode = StringUtils.isNotBlank(barcode.getUnitCode()) ? barcode.getUnitCode() : baseUnitCode;

        BigDecimal factor = BigDecimal.ONE;
        if (!Objects.equals(unitCode, baseUnitCode)) {
            MaterialUnitConversion conversion = conversionMapper.selectOne(
                    Wrappers.<MaterialUnitConversion>lambdaQuery()
                            .eq(MaterialUnitConversion::getMaterialId, material.getId())
                            .eq(MaterialUnitConversion::getFromUnitCode, unitCode)
                            .last("limit 1"));
            Zssert.checkNonNull(conversion, ResultCode.INVALID_PARAMS,
                    "条码[{}]的单位[{}]未配置到基础单位[{}]的换算",
                    barcode.getCode(), unitCode, baseUnitCode);
            factor = conversion.getFactor();
        }

        // 小数位取基础单位的设定，折算结果统一按该精度舍入，避免下游各自决定精度
        Integer decimalPlaces = Optional.ofNullable(unitMapper.selectOne(Wrappers.<Unit>lambdaQuery()
                        .eq(Unit::getCode, baseUnitCode).last("limit 1")))
                .map(Unit::getDecimalPlaces).orElse(0);
        BigDecimal quantity = Optional.ofNullable(req.getQuantity()).orElse(BigDecimal.ONE);
        Zssert.check(BigDecimalUtils.gt0IfNullToZero(quantity), ResultCode.INVALID_PARAMS, "扫码数量必须大于 0");

        return ResolveBarcodeDTO.builder()
                .material(material)
                .barcode(barcode)
                .unitCode(unitCode)
                .factor(factor)
                .decimalPlaces(decimalPlaces)
                .quantity(quantity)
                .baseQuantity(quantity.multiply(factor).setScale(decimalPlaces, RoundingMode.HALF_UP))
                .build();
    }

    @Override
    public IPage<MaterialDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Material> wrapper = req.toQueryWrapper(applicationContext);
        IPage<MaterialDTO> res = page(PageConverter.toMybatis(req, Material.class), wrapper)
                .convert(beanConverter::fromMaterial);
        if (!res.getRecords().isEmpty()) {
            assemble(res.getRecords(), req);
        }
        return res;
    }

    @Override
    public List<MaterialDTO> list(ListReq req) {
        QueryWrapper<Material> wrapper = req.toQueryWrapper(applicationContext)
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<MaterialDTO> list = list(wrapper).stream().map(beanConverter::fromMaterial).toList();
        assemble(list, req);
        return list;
    }

    /** 条码 / 属性值 / 换算行 / 附件按 materialId 批量装配，禁止循环内查库 */
    private void assemble(List<MaterialDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> materialIds = records.stream().map(Material::getId).collect(Collectors.toSet());
        Set<Long> brandIds = records.stream().map(Material::getBrandId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (!brandIds.isEmpty()) {
            Map<Long, String> brandNames = brandMapper.selectList(Wrappers.<Brand>lambdaQuery()
                            .in(Brand::getId, brandIds).last("limit 10000")).stream()
                    .collect(Collectors.toMap(Brand::getId, Brand::getName, (a, b) -> a));
            records.forEach(e -> e.setBrandName(brandNames.get(e.getBrandId())));
        }
        if (Boolean.TRUE.equals(req.getNeedBarcodes()) || Boolean.TRUE.equals(req.getNeedPrimaryBarcode())) {
            Map<Long, List<MaterialBarcode>> barcodes = barcodeMapper.selectList(
                            Wrappers.<MaterialBarcode>lambdaQuery()
                                    .in(MaterialBarcode::getMaterialId, materialIds)
                                    .last("limit 10000")
                                    .orderByAsc(MaterialBarcode::getId)).stream()
                    .collect(Collectors.groupingBy(MaterialBarcode::getMaterialId));
            records.forEach(e -> e.setBarcodes(barcodes.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedPrimaryBarcode())) {
            records.forEach(e -> e.setPrimaryBarcode(
                    Optional.ofNullable(e.getBarcodes()).orElseGet(List::of).stream()
                            .filter(b -> Boolean.TRUE.equals(b.getIsPrimary()))
                            .map(MaterialBarcode::getCode)
                            .findFirst().orElse(null)));
        }
        if (Boolean.TRUE.equals(req.getNeedAttrValues())) {
            Map<Long, List<MaterialAttrValue>> values = attrValueMapper.selectList(
                            Wrappers.<MaterialAttrValue>lambdaQuery()
                                    .in(MaterialAttrValue::getMaterialId, materialIds)
                                    .last("limit 10000")
                                    .orderByAsc(MaterialAttrValue::getAttrId)).stream()
                    .collect(Collectors.groupingBy(MaterialAttrValue::getMaterialId));
            records.forEach(e -> e.setAttrValues(values.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedUnitConversions())) {
            Map<Long, List<MaterialUnitConversion>> conversions = conversionMapper.selectList(
                            Wrappers.<MaterialUnitConversion>lambdaQuery()
                                    .in(MaterialUnitConversion::getMaterialId, materialIds)
                                    .last("limit 10000")
                                    .orderByAsc(MaterialUnitConversion::getFromUnitCode)).stream()
                    .collect(Collectors.groupingBy(MaterialUnitConversion::getMaterialId));
            records.forEach(e -> e.setUnitConversions(conversions.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments = attachmentMapper.selectList(
                            Wrappers.<Attachment>lambdaQuery()
                                    .eq(Attachment::getRefType, RefType.MATERIAL)
                                    .in(Attachment::getRefId, materialIds)
                                    .last("limit 10000")
                                    .orderByAsc(Attachment::getPriority)).stream()
                    .collect(Collectors.groupingBy(Attachment::getRefId));
            records.forEach(e -> e.setAttachments(attachments.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedLogs())) {
            Map<Long, List<Log>> logs = logMapper.selectList(
                            Wrappers.<Log>lambdaQuery()
                                    .eq(Log::getRefType, RefType.MATERIAL)
                                    .in(Log::getRefId, materialIds)
                                    .last("limit 10000")
                                    .orderByDesc(Log::getId)).stream()
                    .collect(Collectors.groupingBy(Log::getRefId));
            records.forEach(e -> e.setLogs(logs.get(e.getId())));
        }
    }

    /** 属性适用范围解析结果：属性定义 + 生效必填 */
    private record AttrScope(Attr attr, boolean required) {
    }
}
