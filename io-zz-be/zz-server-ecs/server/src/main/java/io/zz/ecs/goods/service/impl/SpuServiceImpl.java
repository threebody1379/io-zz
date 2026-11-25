package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.CategoryMapper;
import io.zz.ecs.goods.dao.SpuMapper;
import io.zz.ecs.goods.dao.SpuSkuMapper;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.Category;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.ecs.goods.entity.Spu;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.goods.service.AttachmentService;
import io.zz.ecs.goods.service.AttrRefService;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.ecs.goods.service.SpuService;
import io.zz.mdm.material.MdmBrandApi;
import io.zz.mdm.material.MdmSkuApi;
import io.zz.member.MemberApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 商品 SPU 维护：分类为 ECS 本地数据，品牌 / SKU 身份来自 MDM；
 * 销售 SKU 绑定（{@code goods_spu_sku}）随 SPU 一起全量维护，不提供独立写入口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SpuServiceImpl extends ServiceImpl<SpuMapper, Spu> implements SpuService {

    private static final RefTypeEnum REF_TYPE_SPU = RefTypeEnum.SPU;
    private static final RefTypeEnum REF_TYPE_SPU_SKU = RefTypeEnum.SPU_SKU;

    private final BeanConverter beanConverter;
    private final CategoryMapper categoryMapper;
    private final SpuSkuMapper spuSkuMapper;
    private final AttachmentService attachmentService;
    private final AttrRefService attrRefService;
    private final MdmBrandApi mdmBrandApi;
    private final MdmSkuApi mdmSkuApi;
    /** 权益商品绑定规则的存在性校验沿用 member-server 契约 */
    private final MemberApi memberApi;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Spu spu = req.getSpu();
        Zssert.checkNonNull(spu, "SPU不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(spu.getName(), "SPU名称不能为空");

        SpuDTO exist = Optional.ofNullable(spu.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (spu.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "SPU不存在");
        }

        spu.setCategoryName(Optional.ofNullable(spu.getCategoryId())
                .map(categoryMapper::selectById)
                .map(Category::getName)
                .orElse(null));
        spu.setBrandName(resolveBrandName(spu.getBrandId()));

        if (spu.getId() == null) {
            if (spu.getCode() != null) {
                Zssert.check(count(Wrappers.<Spu>lambdaQuery()
                        .eq(Spu::getCode, spu.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "SPU编码[{}]已存在", spu.getCode());
            } else {
                spu.setCode(IdWorker.getIdStr(Spu.class));
            }
            if (spu.getPriority() == null) {
                spu.setPriority(0);
            }
            if (spu.getStatus() == null) {
                spu.setStatus(EnableEnum.ENABLE);
            }
            spu.setCreator(req.getOperator().getOperatorName());
            spu.setCreatorId(req.getOperator().getOperatorId());
            spu.setModifier(req.getOperator().getOperatorName());
            spu.setModifierId(req.getOperator().getOperatorId());
            save(spu);
        } else {
            spu.setCode(exist.getCode());
            spu.setModifier(req.getOperator().getOperatorName());
            spu.setModifierId(req.getOperator().getOperatorId());
            if (MybatisPlusHelper.nonNullContent(spu, "id")) {
                updateById(spu);
            }
        }

        // null 表示不修改，空数组表示清空
        if (req.getAttrs() != null) {
            attrRefService.replaceRefs(REF_TYPE_SPU, spu.getId(), req.getAttrs(), req.getOperator());
        }
        if (req.getAttachments() != null) {
            attachmentService.replaceByRef(REF_TYPE_SPU, spu.getId(), req.getAttachments(),
                    req.getOperator());
        }
        if (req.getSkus() != null) {
            replaceSkus(spu, req.getSkus(), req.getOperator());
        }

        return UpsertDTO.builder().spu(list(ListReq.builder()
                .id(spu.getId()).needAttrs(true).needSku(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException)).build();
    }

    /** 品牌是 MDM 主数据：SPU 只存 ID，名称按启用主档回显并校验引用有效 */
    private String resolveBrandName(Long brandId) {
        if (brandId == null) {
            return null;
        }
        return mdmBrandApi.list(MdmBrandApi.ListReq.builder()
                        .ids(Set.of(brandId)).status(EnableEnum.ENABLE).limitSize(1).build())
                .stream().findFirst()
                .map(vo -> {
                    Zssert.check(EnableEnum.ENABLE == vo.getStatus(),
                            ResultCode.INVALID_PARAMS, "品牌[{}]已停用", brandId);
                    return vo.getName();
                })
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("品牌[{}]不存在", brandId));
    }

    /** 销售 SKU 绑定：按请求数组全量覆盖，逐条从 MDM 回填身份快照 */
    private void replaceSkus(Spu spu, List<SpuSkuUpsert> rows, WebOperator operator) {
        List<SpuSku> existing = spuSkuMapper.selectList(Wrappers.<SpuSku>lambdaQuery()
                .eq(SpuSku::getSpuId, spu.getId())
                .last("limit 10000"));
        Map<Long, SpuSku> existingById = existing.stream()
                .collect(Collectors.toMap(SpuSku::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = rows.stream().map(SpuSkuUpsert::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());

        // 移除的绑定连带清理销售属性与附件（子表无 tenant_id，归属由父表决定）
        List<Long> removedIds = existing.stream().map(SpuSku::getId)
                .filter(id -> !keepIds.contains(id)).toList();
        if (!CollectionUtils.isEmpty(removedIds)) {
            spuSkuMapper.deleteBatchIds(removedIds);
            removedIds.forEach(id -> {
                attrRefService.replaceRefs(REF_TYPE_SPU_SKU, id, List.of(), operator);
                attachmentService.replaceByRef(REF_TYPE_SPU_SKU, id, List.of(), operator);
            });
        }

        if (rows.isEmpty()) {
            return;
        }
        Set<Long> mdSkuIds = rows.stream().map(SpuSkuUpsert::getMdSkuId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Zssert.checkNotEmpty(mdSkuIds, ResultCode.INVALID_PARAMS, "销售SKU必须指定MDM SKU");
        Map<Long, MdmSkuApi.SkuVO> mdSkus = mdmSkuApi.list(MdmSkuApi.ListReq.builder()
                        .ids(mdSkuIds).limitSize(mdSkuIds.size()).build())
                .stream().collect(Collectors.toMap(MdmSkuApi.SkuVO::getId, Function.identity(), (a, b) -> a));
        // 未保留的绑定行已删除，其 MDM SKU 身份已释放；这里只统计本次请求内的重复
        Set<Long> boundMdSkuIds = new HashSet<>();

        for (SpuSkuUpsert row : rows) {
            Zssert.checkNonNull(row.getMdSkuId(), "MDM SKU不能为空");
            MdmSkuApi.SkuVO mdSku = mdSkus.get(row.getMdSkuId());
            Zssert.checkNonNull(mdSku, ResultCode.INVALID_PARAMS, "MDM SKU[{}]不存在", row.getMdSkuId());
            Zssert.check(EnableEnum.ENABLE == mdSku.getStatus(), ResultCode.INVALID_PARAMS,
                    "MDM SKU[{}]已停用", row.getMdSkuId());
            Zssert.check(boundMdSkuIds.add(row.getMdSkuId()), ResultCode.INVALID_PARAMS,
                    "同一SPU不能重复绑定MDM SKU[{}]", row.getMdSkuId());

            SpuSku old = row.getId() == null ? null : existingById.get(row.getId());
            if (row.getId() != null) {
                Zssert.checkNonNull(old, ResultCode.ENTITY_NOT_FOUND, "销售SKU绑定不存在");
                Zssert.check(Objects.equals(old.getSpuId(), spu.getId()), ResultCode.INVALID_PARAMS,
                        "销售SKU绑定不属于当前SPU");
            }
            SpuSkuBuilder builder = new SpuSkuBuilder(spu, mdSku, old, row);
            SpuSku entity = builder.build();
            if (entity.getId() == null) {
                entity.setCreator(operator.getOperatorName());
                entity.setCreatorId(operator.getOperatorId());
                spuSkuMapper.insert(entity);
            } else {
                entity.setModifier(operator.getOperatorName());
                entity.setModifierId(operator.getOperatorId());
                if (MybatisPlusHelper.nonNullContent(entity, "id")) {
                    spuSkuMapper.updateById(entity);
                }
            }

            if (row.getAttrs() != null) {
                List<AttrRef> refs = row.getAttrs().stream()
                        .filter(a -> a.getAttrId() != null)
                        .<AttrRef>map(a -> AttrRef.builder()
                                .attrId(a.getAttrId())
                                .attrCode(a.getAttrCode())
                                .attrName(a.getAttrName())
                                .attrValue(a.getAttrValue())
                                .build())
                        .toList();
                attrRefService.replaceRefs(REF_TYPE_SPU_SKU, entity.getId(), refs, operator);
            }
            if (row.getAttachments() != null) {
                attachmentService.replaceByRef(REF_TYPE_SPU_SKU, entity.getId(),
                        row.getAttachments(), operator);
            }
        }
    }

    /** 将请求 + MDM 快照合并成一条销售 SKU 绑定记录 */
    private class SpuSkuBuilder {
        private final Spu spu;
        private final MdmSkuApi.SkuVO mdSku;
        private final SpuSku old;
        private final SpuSkuUpsert row;

        SpuSkuBuilder(Spu spu, MdmSkuApi.SkuVO mdSku, SpuSku old, SpuSkuUpsert row) {
            this.spu = spu;
            this.mdSku = mdSku;
            this.old = old;
            this.row = row;
        }

        SpuSku build() {
            boolean isNew = old == null;
            SpuSku.ProductType type = row.getType() != null ? row.getType()
                    : (old != null && old.getType() != null ? old.getType() : fromMaterialType(mdSku));
            List<SpuSku.DeliveryType> deliveryMethods = row.getDeliveryMethods() != null
                    ? row.getDeliveryMethods()
                    : (old != null ? old.getDeliveryMethods() : fromMdDeliveryMethods(mdSku.getDeliveryMethods()));
            if (deliveryMethods != null) {
                Zssert.check(type.getAvailableDeliveryTypes().containsAll(
                                deliveryMethods.stream().filter(Objects::nonNull).collect(Collectors.toSet())),
                        ResultCode.INVALID_PARAMS, "商品类型[{}]不支持所声明的履约方式，可选：{}",
                        type.getDesc(), type.getAvailableDeliveryTypes());
            }

            // 编辑未带 deliverCode 时沿用库中值；虚拟交付必须有编码，实物一律清空
            String deliverCode = row.getDeliverCode() != null
                    ? row.getDeliverCode() : (old != null ? old.getDeliverCode() : null);
            if (type.isVirtual()) {
                Zssert.checkStringNotEmpty(deliverCode, "权益商品必须指定交付编码");
                Zssert.check(!memberApi.listBenefitRules(MemberApi.BenefitRuleListReq.builder()
                                .code(deliverCode).limitSize(1).build()).isEmpty(),
                        ResultCode.INVALID_PARAMS, "交付编码[{}]对应的权益规则不存在", deliverCode);
            } else {
                deliverCode = "";
            }

            return SpuSku.builder()
                    .id(row.getId())
                    .spuId(spu.getId())
                    .mdSkuId(mdSku.getId())
                    .mdSkuCode(mdSku.getCode())
                    .mdSkuName(mdSku.getName())
                    .mdSkuSpec(mdSku.getSpec())
                    .mdSkuImage(mdSku.getImage())
                    .price(row.getPrice() != null ? row.getPrice()
                            : (old != null ? old.getPrice() : BigDecimal.ZERO))
                    .marketPrice(row.getMarketPrice() != null ? row.getMarketPrice()
                            : (old != null ? old.getMarketPrice() : null))
                    .priority(row.getPriority() != null ? row.getPriority()
                            : (old != null ? old.getPriority() : 0))
                    .status(row.getStatus() != null ? row.getStatus()
                            : (old != null ? old.getStatus() : EnableEnum.ENABLE))
                    .type(type)
                    .deliveryMethods(deliveryMethods)
                    .deliverCode(deliverCode)
                    .orgId(spu.getOrgId())
                    .orgName(spu.getOrgName())
                    .build();
        }
    }

    /** MDM 虚拟物料对应权益商品，其余按实物处理 */
    private static SpuSku.ProductType fromMaterialType(MdmSkuApi.SkuVO mdSku) {
        return "VIRTUAL".equals(mdSku.getMaterialType())
                ? SpuSku.ProductType.BENEFIT : SpuSku.ProductType.PHYSICAL;
    }

    private static List<SpuSku.DeliveryType> fromMdDeliveryMethods(List<String> methods) {
        if (CollectionUtils.isEmpty(methods)) {
            return Collections.emptyList();
        }
        List<SpuSku.DeliveryType> result = new ArrayList<>();
        methods.forEach(code -> {
            try {
                result.add(SpuSku.DeliveryType.valueOf(code));
            } catch (IllegalArgumentException ignored) {
                // MDM 新增履约方式而销售域尚未支持时不静默放行：由后续类型白名单校验拦截
                log.warn("忽略MDM SKU不支持的履约方式[{}]", code);
            }
        });
        return result.isEmpty() ? null : result;
    }

    @Override
    public IPage<SpuDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Spu> wrapper = req.toQueryWrapper();
        IPage<Spu> page = page(PageConverter.toMybatis(req, Spu.class), wrapper);
        IPage<SpuDTO> res = page.convert(beanConverter::fromSpu);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<SpuDTO> list(ListReq req) {
        QueryWrapper<Spu> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(Spu::getPriority).orderByAsc(Spu::getId);
        }
        List<SpuDTO> records = list(wrapper).stream()
                .map(beanConverter::fromSpu)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Spu.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /** 关联数据一律批量查 + groupingBy，禁止在循环里查库。 */
    private void assemble(List<SpuDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Long> spuIds = records.stream().map(SpuDTO::getId).toList();
        if (BooleanUtils.isTrue(req.getNeedAttrs())) {
            Map<Long, List<AttrRef>> refMap = attrRefService.listByRefs(REF_TYPE_SPU, spuIds);
            records.forEach(r -> r.setAttrs(refMap.getOrDefault(r.getId(), List.of()).stream()
                    .map(ar -> SpuAttrValueDTO.builder()
                            .attrId(ar.getAttrId())
                            .attrCode(ar.getAttrCode())
                            .attrName(ar.getAttrName())
                            .attrValue(ar.getAttrValue())
                            .build())
                    .collect(Collectors.toList())));
        }
        if (BooleanUtils.isTrue(req.getNeedAttachments())) {
            Map<Long, List<io.zz.ecs.goods.entity.Attachment>> attachments =
                    attachmentService.listByRefs(REF_TYPE_SPU, spuIds);
            records.forEach(e -> e.setAttachments(attachments.getOrDefault(e.getId(), List.of())));
        }
        if (BooleanUtils.isTrue(req.getNeedSku())) {
            Map<Long, List<SpuSku>> skuMap = spuSkuMapper.selectList(Wrappers.<SpuSku>lambdaQuery()
                            .in(SpuSku::getSpuId, spuIds)
                            .last("limit 10000")
                            .orderByAsc(SpuSku::getPriority)
                            .orderByAsc(SpuSku::getId))
                    .stream().collect(Collectors.groupingBy(SpuSku::getSpuId));
            records.forEach(e -> e.setSkus(skuMap.getOrDefault(e.getId(), List.of()).stream()
                    .map(beanConverter::fromSpuSku)
                    .collect(Collectors.toList())));
        }
    }
}
