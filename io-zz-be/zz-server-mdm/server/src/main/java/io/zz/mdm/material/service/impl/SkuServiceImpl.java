package io.zz.mdm.material.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.foundation.dao.AttrMapper;
import io.zz.mdm.foundation.dao.AttachmentMapper;
import io.zz.mdm.foundation.dao.CategoryMapper;
import io.zz.mdm.foundation.entity.Attr;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
import io.zz.mdm.foundation.entity.RefType;
import io.zz.mdm.foundation.entity.Attr.AttrType;
import io.zz.mdm.foundation.entity.Attr.ValueType;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.mdm.material.dao.BrandMapper;
import io.zz.mdm.material.dao.MaterialMapper;
import io.zz.mdm.material.dao.SkuAttrValueMapper;
import io.zz.mdm.material.dao.SkuMapper;
import io.zz.mdm.material.entity.Brand;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.Sku;
import io.zz.mdm.material.entity.Sku.DeliveryType;
import io.zz.mdm.material.entity.SkuAttrValue;
import io.zz.mdm.material.event.inner.MdmEventCode;
import io.zz.mdm.material.event.inner.payload.SkuUpsertedPayload;
import io.zz.mdm.material.service.BeanConverter;
import io.zz.mdm.material.service.SkuService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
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
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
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
public class SkuServiceImpl extends ServiceImpl<SkuMapper, Sku> implements SkuService {

    /** 允许显式置空的属性（与 md_sku 可空列一一对应） */
    private static final Set<String> SKU_NULLABLE_FIELDS = Set.of(
            "categoryId", "brandId", "price", "image", "spec", "barcode", "deliverCode", "remark");

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final MaterialMapper materialMapper;
    private final CategoryMapper categoryMapper;
    private final BrandMapper brandMapper;
    private final AttrMapper attrMapper;
    private final AttachmentMapper attachmentMapper;
    private final SkuAttrValueMapper attrValueMapper;
    private final EventProducer eventProducer;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Sku sku = req.getSku();
        Zssert.checkNonNull(sku, "SKU不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(sku.getName(), ResultCode.INVALID_PARAMS, "SKU名称不能为空");
        sku.setName(sku.getName().trim());

        // 必须在回填 code / materialId / categoryId / modifier 之前判定，否则任何请求都会被视为「有内容需要更新」
        SkuDTO exist = sku.getId() == null ? null
                : list(ListReq.builder().id(sku.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(sku.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "SKU不存在");
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(sku, "id", "version");

        // 可空字符串统一规范化为 NULL；更新时由 updateNullFields 显式置空
        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        req.setUpdateNullFields(nullFields);
        if (sku.getPrice() != null) {
            Zssert.check(sku.getPrice().signum() >= 0, ResultCode.INVALID_PARAMS,
                    "推荐售价不能为负数");
            Zssert.check(sku.getPrice().scale() <= 2, ResultCode.INVALID_PARAMS,
                    "推荐售价最多保留 2 位小数");
        }
        normalizeNullable(sku::getImage, sku::setImage, "image", nullFields, sku.getId() != null);
        if (StringUtils.isNotBlank(sku.getImage())) {
            Zssert.check(sku.getImage().length() <= 512, ResultCode.INVALID_PARAMS,
                    "主图地址不能超过 512 字符");
        }
        normalizeNullable(sku::getSpec, sku::setSpec, "spec", nullFields, sku.getId() != null);
        normalizeNullable(sku::getBarcode, sku::setBarcode, "barcode", nullFields, sku.getId() != null);
        normalizeNullable(sku::getRemark, sku::setRemark, "remark", nullFields, sku.getId() != null);
        boolean nullPayload = !nullFields.isEmpty();

        // 物料必须存在且启用；更新未传 materialId 时沿用旧值（不视为字段变更）
        Long materialId = sku.getMaterialId() != null ? sku.getMaterialId()
                : exist == null ? null : exist.getMaterialId();
        Zssert.checkNonNull(materialId, ResultCode.INVALID_PARAMS, "所属物料不能为空");
        Material material = materialMapper.selectById(materialId);
        Zssert.checkNonNull(material, ResultCode.INVALID_PARAMS, "物料不存在");
        Zssert.check(material.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS,
                "物料[{}]已禁用", material.getCode());
        sku.setMaterialId(materialId);

        // 物料类型冗余自物料，前端不可指定；换物料或类型变更时强制推进版本并回填，保证冗余列与物料同步
        sku.setMaterialType(material.getMaterialType());
        boolean materialChanged = exist != null && !Objects.equals(exist.getMaterialId(), materialId);
        boolean typeChanged = exist != null && exist.getMaterialType() != material.getMaterialType();
        if (typeChanged) {
            nonNullContent = true;
        }

        // 履约方式：新增 / 换物料 / 物料类型变更时未声明填缺省，显式声明须为缺省集合的非空子集；
        // 普通更新未传时保持原值，不把已声明的子集冲成全缺省
        List<DeliveryType> allowed = Sku.defaultDeliveryTypes(material.getMaterialType());
        List<DeliveryType> declared = sku.getDeliveryMethods();
        if (exist == null || materialChanged || typeChanged) {
            if (declared == null || declared.isEmpty()) {
                sku.setDeliveryMethods(allowed);
            } else {
                checkDeliveryMethods(declared, allowed);
            }
        } else if (declared != null && !declared.isEmpty()) {
            checkDeliveryMethods(declared, allowed);
        }

        // 交付物编码仅虚拟物料可填，实物 SKU 必须为空；换物料到实物料时原编码需显式置空
        if (StringUtils.isNotBlank(sku.getDeliverCode())) {
            Zssert.check(material.getMaterialType().isVirtual(), ResultCode.INVALID_PARAMS,
                    "仅有虚拟物料的 SKU 可填交付物编码");
        }

        // SKU 分类：存在、类型匹配且启用；显式置空 categoryId 时按「无分类」处理
        boolean clearingCategory = nullFields.contains("categoryId");
        Long effectiveCategoryId = clearingCategory ? null : Optional.ofNullable(sku.getCategoryId())
                .orElseGet(() -> Optional.ofNullable(exist).map(Sku::getCategoryId).orElse(null));
        if (effectiveCategoryId != null) {
            Category category = categoryMapper.selectById(effectiveCategoryId);
            Zssert.checkNonNull(category, ResultCode.INVALID_PARAMS, "SKU分类不存在");
            Zssert.check(category.getType() == CategoryType.SKU, ResultCode.INVALID_PARAMS, "SKU分类不存在");
            Zssert.check(category.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "SKU分类[{}]已禁用", category.getName());
        }
        sku.setCategoryId(effectiveCategoryId);

        // 品牌：显式置空时跳过校验；传入品牌须存在且启用
        boolean clearingBrand = nullFields.contains("brandId");
        if (!clearingBrand && sku.getBrandId() != null) {
            Brand brand = brandMapper.selectById(sku.getBrandId());
            Zssert.checkNonNull(brand, ResultCode.INVALID_PARAMS, "品牌不存在");
            Zssert.check(brand.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "品牌[{}]已禁用", brand.getCode());
        }

        // 条码租户内可空唯一
        if (StringUtils.isNotBlank(sku.getBarcode()) && (exist == null
                || !Objects.equals(sku.getBarcode(), exist.getBarcode()))) {
            Zssert.check(count(Wrappers.<Sku>lambdaQuery().eq(Sku::getBarcode, sku.getBarcode())
                    .ne(exist != null, Sku::getId, exist == null ? null : exist.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "SKU条码[{}]已存在", sku.getBarcode());
        }

        // 属性定义按 type=SKU 全局可用；存量取值只在未提交 attrValues 时按需读取
        Map<Long, AttrScope> attrScope = resolveAttrScope();
        List<SkuAttrValue> existAttrValues = req.getAttrValues() != null || exist == null || attrScope.isEmpty()
                ? List.of()
                : attrValueMapper.selectList(Wrappers.<SkuAttrValue>lambdaQuery()
                        .eq(SkuAttrValue::getSkuId, sku.getId()).last("limit 10000"));
        List<Long> outOfScopeAttrValueIds = existAttrValues.stream()
                .filter(value -> !attrScope.containsKey(value.getAttrId()))
                .map(SkuAttrValue::getId).filter(Objects::nonNull).toList();
        boolean childPayload = req.getAttrValues() != null || req.getAttachments() != null
                || !outOfScopeAttrValueIds.isEmpty();

        SkuDTO before = exist;
        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(sku.getCode())) {
                sku.setCode(seqnoClient.next(Sku.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Sku>lambdaQuery().eq(Sku::getCode, sku.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "SKU编码[{}]已存在", sku.getCode());
            if (sku.getStatus() == null) {
                sku.setStatus(EnableEnum.ENABLE);
            }
            sku.setVersion(null);
            sku.setCreator(req.getOperator().getOperatorName());
            sku.setCreatorId(req.getOperator().getOperatorId());
            sku.setModifier(req.getOperator().getOperatorName());
            sku.setModifierId(req.getOperator().getOperatorId());
            try {
                save(sku);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("SKU编码[{}]或条码已存在", sku.getCode());
            }
            isChanged = true;
        } else {
            Zssert.checkNonNull(sku.getVersion(), ResultCode.INVALID_PARAMS,
                    "更新SKU必须携带version（列表/详情返回的乐观锁版本号）");
            if (nonNullContent || nullPayload || childPayload) {
                boolean locked = update(Wrappers.<Sku>lambdaUpdate()
                        .eq(Sku::getId, sku.getId())
                        .eq(Sku::getVersion, sku.getVersion())
                        .set(Sku::getVersion, sku.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "SKU已被他人修改，请刷新后重试");
            }
            sku.setVersion(null);
            sku.setCode(exist.getCode());
            sku.setModifier(req.getOperator().getOperatorName());
            sku.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(sku);
            if (nullPayload) {
                UpdateWrapper<Sku> nullUpdater = Wrappers.<Sku>update().eq("id", sku.getId());
                nullFields.forEach(field -> {
                    Zssert.check(SKU_NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Sku.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        // 属性值：传 null 不改动，传空列表清空，传入列表全量覆盖；未提交时只清理越界行并校验必填
        List<SkuAttrValue> afterAttrValues;
        if (req.getAttrValues() != null) {
            boolean changed = saveAttrValues(sku.getId(), attrScope, req.getAttrValues(), req.getOperator(), before);
            afterAttrValues = changed || before == null ? req.getAttrValues() : before.getAttrValues();
            isChanged = changed || isChanged;
        } else {
            if (before != null) {
                before.setAttrValues(existAttrValues);
            }
            boolean removed = reconcileAttrValues(attrScope, existAttrValues, outOfScopeAttrValueIds);
            afterAttrValues = existAttrValues.stream()
                    .filter(value -> !outOfScopeAttrValueIds.contains(value.getId())).toList();
            isChanged = removed || isChanged;
        }

        // 附件：传 null 不修改，传空列表清空，传入列表全量覆盖（通用表 ref_type=SKU）
        List<Attachment> afterAttachments = null;
        if (req.getAttachments() != null) {
            boolean changed = saveAttachments(sku.getId(), req.getAttachments(), req.getOperator(), before);
            afterAttachments = changed || before == null ? req.getAttachments() : before.getAttachments();
            isChanged = changed || isChanged;
        }

        SkuDTO upserted = list(ListReq.builder().id(sku.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            upserted.setAttrValues(afterAttrValues);
            upserted.setAttachments(afterAttachments);
            eventProducer.send(MdmEventCode.SKU_UPSERTED, SkuUpsertedPayload.builder()
                    .newValue(upserted)
                    .oldValue(before)
                    .operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().sku(upserted).build();
    }

    /** 显式声明的履约方式必须非空且落在物料类型允许的缺省集合内 */
    private void checkDeliveryMethods(List<DeliveryType> declared, List<DeliveryType> allowed) {
        Zssert.check(declared.stream().noneMatch(Objects::isNull), ResultCode.INVALID_PARAMS,
                "履约方式不能包含空值");
        Zssert.check(allowed.containsAll(declared), ResultCode.INVALID_PARAMS,
                "履约方式只能是允许集合{}的子集", allowed);
    }

    /** 空串按「清空」处理：新增直接存 NULL，更新追加到 updateNullFields */
    private void normalizeNullable(java.util.function.Supplier<String> getter,
                                   java.util.function.Consumer<String> setter,
                                   String property, List<String> nullFields, boolean isUpdate) {
        String value = getter.get();
        if (value == null) {
            return;
        }
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            setter.accept(null);
            if (isUpdate && !nullFields.contains(property)) {
                nullFields.add(property);
            }
        } else if (!Objects.equals(value, normalized)) {
            setter.accept(normalized);
        }
    }

    /** 附件全量覆盖：旧行回填快照用于事件 oldValue，名称/地址校验，ref_type 固定为 SKU */
    private boolean saveAttachments(Long skuId, List<Attachment> attachments,
                                    WebOperator operator, SkuDTO before) {
        List<Attachment> existing = attachmentMapper.selectList(Wrappers.<Attachment>lambdaQuery()
                .eq(Attachment::getRefType, RefType.SKU)
                .eq(Attachment::getRefId, skuId)
                .last("limit 10000"));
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
            Zssert.check(attachment.getName().length() <= 255, ResultCode.INVALID_PARAMS,
                    "附件名称不能超过 255 字符");
            Zssert.check(attachment.getUrl().length() <= 512, ResultCode.INVALID_PARAMS,
                    "附件地址不能超过 512 字符");
            if (attachment.getFileType() == null) {
                attachment.setFileType(FileTypeEnum.IMAGE);
            }
            if (attachment.getPriority() == null) {
                attachment.setPriority(0);
            }
            if (attachment.getId() == null) {
                inserts.add(attachment.toBuilder()
                        .refType(RefType.SKU)
                        .refId(skuId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(attachment.getId()),
                        ResultCode.INVALID_PARAMS, "附件不属于当前SKU");
                updates.add(attachment.toBuilder()
                        .refType(RefType.SKU)
                        .refId(skuId)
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

    /** 属性值全量覆盖：旧行回填快照，删除未保留行，按 SKU 属性定义校验并冗余编码/名称 */
    private boolean saveAttrValues(Long skuId, Map<Long, AttrScope> scope,
                                   List<SkuAttrValue> values, WebOperator operator, SkuDTO before) {
        validateAttrValues(scope, values);

        List<SkuAttrValue> existing = attrValueMapper.selectList(Wrappers.<SkuAttrValue>lambdaQuery()
                .eq(SkuAttrValue::getSkuId, skuId).last("limit 10000"));
        if (before != null) {
            before.setAttrValues(existing);
        }
        Map<Long, SkuAttrValue> existingById = existing.stream()
                .collect(Collectors.toMap(SkuAttrValue::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = values.stream().map(SkuAttrValue::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(SkuAttrValue::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        boolean changed = !toDelete.isEmpty();
        if (changed) {
            attrValueMapper.deleteBatchIds(toDelete);
        }

        Set<Long> seenAttrIds = new HashSet<>();
        List<SkuAttrValue> inserts = new ArrayList<>();
        List<SkuAttrValue> updates = new ArrayList<>();
        for (SkuAttrValue value : values) {
            Zssert.checkNonNull(value.getAttrId(), ResultCode.INVALID_PARAMS, "属性ID不能为空");
            Zssert.check(seenAttrIds.add(value.getAttrId()), ResultCode.INVALID_PARAMS,
                    "属性[{}]重复", value.getAttrId());
            Attr attr = attrMapper.selectById(value.getAttrId());
            Zssert.checkNonNull(attr, ResultCode.INVALID_PARAMS, "属性定义不存在");
            Zssert.check(attr.getType() == AttrType.SKU, ResultCode.INVALID_PARAMS, "属性类型不匹配");

            if (value.getId() == null) {
                inserts.add(value.toBuilder()
                        .skuId(skuId)
                        .attrCode(attr.getCode())
                        .attrName(attr.getName())
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(value.getId()),
                        ResultCode.INVALID_PARAMS, "属性值不属于当前SKU");
                updates.add(value.toBuilder()
                        .skuId(skuId)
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
    private void validateAttrValues(Map<Long, AttrScope> scope, List<SkuAttrValue> values) {
        Set<Long> submitted = new HashSet<>();
        for (SkuAttrValue value : values) {
            Zssert.checkNonNull(value.getAttrId(), ResultCode.INVALID_PARAMS, "属性ID不能为空");
            AttrScope item = scope.get(value.getAttrId());
            if (item == null) {
                Attr attr = attrMapper.selectById(value.getAttrId());
                Zssert.checkNonNull(attr, ResultCode.INVALID_PARAMS, "属性定义不存在");
                Zssert.check(attr.getType() == AttrType.SKU, ResultCode.INVALID_PARAMS,
                        "属性[{}]类型不匹配", attr.getCode());
                Zssert.check(false, ResultCode.INVALID_PARAMS,
                        "属性[{}]不适用于当前SKU", attr.getCode());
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

    /** 未提交 attrValues 时只清理已删除属性定义的越界行，不重写有效值 */
    private boolean reconcileAttrValues(Map<Long, AttrScope> scope, List<SkuAttrValue> existing,
                                        List<Long> toDelete) {
        if (!toDelete.isEmpty()) {
            attrValueMapper.deleteBatchIds(toDelete);
        }
        Set<Long> submitted = existing.stream()
                .filter(value -> !toDelete.contains(value.getId()))
                .filter(value -> StringUtils.isNotBlank(value.getAttrValue()))
                .map(SkuAttrValue::getAttrId).collect(Collectors.toSet());
        validateRequiredAttrs(scope, submitted);
        return !toDelete.isEmpty();
    }

    private void validateRequiredAttrs(Map<Long, AttrScope> scope, Set<Long> submitted) {
        scope.forEach((attrId, item) -> {
            if (!item.required() || item.attr().getStatus() != EnableEnum.ENABLE
                    || submitted.contains(attrId)) {
                return;
            }
            Zssert.check(false, ResultCode.INVALID_PARAMS, "属性[{}]必填", item.attr().getName());
        });
    }

    /** SKU 属性全局可用（type = SKU），不绑定分类 */
    private Map<Long, AttrScope> resolveAttrScope() {
        return attrMapper.selectList(Wrappers.<Attr>lambdaQuery()
                        .eq(Attr::getType, AttrType.SKU)
                        .last("limit 10000")).stream()
                .collect(Collectors.toMap(Attr::getId,
                        attr -> new AttrScope(attr, Boolean.TRUE.equals(attr.getIsRequired())),
                        (a, b) -> a));
    }

    /** SELECT 命中候选项、MULTI_SELECT 为候选数组、NUMBER / DATE 可解析、长度不超列宽 */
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

    @Override
    public IPage<SkuDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Sku> wrapper = req.toQueryWrapper(applicationContext);
        IPage<SkuDTO> res = page(PageConverter.toMybatis(req, Sku.class), wrapper)
                .convert(beanConverter::fromSku);
        if (!res.getRecords().isEmpty()) {
            assemble(res.getRecords(), req);
        }
        return res;
    }

    @Override
    public List<SkuDTO> list(ListReq req) {
        QueryWrapper<Sku> wrapper = req.toQueryWrapper(applicationContext)
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<SkuDTO> list = list(wrapper).stream().map(beanConverter::fromSku).toList();
        assemble(list, req);
        return list;
    }

    /** 物料 / 分类 / 属性值按 ID 批量装配，禁止循环查库；租户过滤由主表查询自带 */
    private void assemble(List<SkuDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> skuIds = records.stream().map(Sku::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> materialIds = records.stream().map(Sku::getMaterialId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (!materialIds.isEmpty()) {
            Map<Long, Material> materials = materialMapper.selectList(
                            Wrappers.<Material>lambdaQuery().in(Material::getId, materialIds)
                                    .last("limit 10000")).stream()
                    .collect(Collectors.toMap(Material::getId, Function.identity(), (a, b) -> a));
            records.forEach(sku -> {
                Material material = materials.get(sku.getMaterialId());
                if (material != null) {
                    sku.setMaterialCode(material.getCode());
                    sku.setMaterialName(material.getName());
                    sku.setMaterialSpec(material.getSpec());
                }
            });
        }
        Set<Long> categoryIds = records.stream().map(Sku::getCategoryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (!categoryIds.isEmpty()) {
            Map<Long, String> categoryNames = categoryMapper.selectList(
                            Wrappers.<Category>lambdaQuery().in(Category::getId, categoryIds)
                                    .last("limit 10000")).stream()
                    .collect(Collectors.toMap(Category::getId, Category::getName, (a, b) -> a));
            records.forEach(sku -> sku.setCategoryName(categoryNames.get(sku.getCategoryId())));
        }
        Set<Long> brandIds = records.stream().map(Sku::getBrandId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (!brandIds.isEmpty()) {
            Map<Long, String> brandNames = brandMapper.selectList(Wrappers.<Brand>lambdaQuery()
                            .in(Brand::getId, brandIds).last("limit 10000")).stream()
                    .collect(Collectors.toMap(Brand::getId, Brand::getName, (a, b) -> a));
            records.forEach(sku -> sku.setBrandName(brandNames.get(sku.getBrandId())));
        }
        if (Boolean.TRUE.equals(req.getNeedAttrValues())) {
            Map<Long, List<SkuAttrValue>> values = attrValueMapper.selectList(
                            Wrappers.<SkuAttrValue>lambdaQuery().in(SkuAttrValue::getSkuId, skuIds)
                                    .last("limit 10000").orderByAsc(SkuAttrValue::getAttrId)).stream()
                    .collect(Collectors.groupingBy(SkuAttrValue::getSkuId));
            records.forEach(sku -> sku.setAttrValues(values.get(sku.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments = attachmentMapper.selectList(
                            Wrappers.<Attachment>lambdaQuery()
                                    .eq(Attachment::getRefType, RefType.SKU)
                                    .in(Attachment::getRefId, skuIds)
                                    .last("limit 10000")
                                    .orderByAsc(Attachment::getPriority)).stream()
                    .collect(Collectors.groupingBy(Attachment::getRefId));
            records.forEach(sku -> sku.setAttachments(attachments.get(sku.getId())));
        }
    }

    /** 属性适用范围解析结果：属性定义 + 生效必填 */
    private record AttrScope(Attr attr, boolean required) {
    }
}
