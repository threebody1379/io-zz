package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.SkuMapper;
import io.zz.ecs.goods.dao.SpuMapper;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.goods.entity.Spu;
import io.zz.ecs.goods.service.AttachmentService;
import io.zz.ecs.goods.service.AttrRefService;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.ecs.goods.service.SkuService;
import io.zz.ecs.member.benefit.dao.MemberBenefitRuleMapper;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 商品 SKU 维护：归属 SPU，分类 / 品牌从 SPU 冗余；销售属性取值存于 goods_attr_ref（replace 语义）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SkuServiceImpl extends ServiceImpl<SkuMapper, Sku> implements SkuService {

    private static final RefTypeEnum REF_TYPE_SKU = RefTypeEnum.SKU;

    private final BeanConverter beanConverter;
    private final SpuMapper spuMapper;
    private final AttrRefService attrRefService;
    private final AttachmentService attachmentService;
    /** 权益商品绑定的规则要做引用完整性校验（只校验存在，不做禁用状态保护，留到履约发放时告警） */
    private final MemberBenefitRuleMapper memberBenefitRuleMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Sku sku = req.getSku();
        Zssert.checkNonNull(sku, "SKU不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(sku.getName(), "SKU名称不能为空");
        Zssert.checkNonNull(sku.getSpuId(), "所属SPU不能为空");

        SkuDTO exist = Optional.ofNullable(sku.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (sku.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "SKU不存在");
        }

        // 从 SPU 冗余分类 / 品牌信息
        Spu spu = Optional.ofNullable(spuMapper.selectById(sku.getSpuId()))
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("所属SPU不存在"));
        sku.setSpuName(spu.getName());
        sku.setCategoryId(spu.getCategoryId());
        sku.setCategoryName(spu.getCategoryName());
        sku.setBrandId(spu.getBrandId());
        sku.setBrandName(spu.getBrandName());

        // 商品类型：编辑未带 type 时保持原值（updateById 忽略 null）；新增统一兜底实物
        Sku.ProductType finalType = sku.getType() != null
                ? sku.getType()
                : (exist != null && exist.getType() != null
                        ? exist.getType() : Sku.ProductType.PHYSICAL);
        if (sku.getId() == null) {
            sku.setType(finalType);
        }

        // 虚拟交付商品（当前仅 BENEFIT）必须指定一个存在的交付编码；实物商品一律清空。
        // 编辑未带 deliverCode 时沿用库中值，避免只改其它字段就被误判为未绑定；
        // 用 finalType 而非 sku.getType()，保证编辑未带 type 时按库中类型判断。
        String deliverCode = sku.getDeliverCode() != null
                ? sku.getDeliverCode()
                : (exist != null ? exist.getDeliverCode() : null);
        if (finalType.isVirtual()) {
            Zssert.checkStringNotEmpty(deliverCode, "权益商品必须指定交付编码");
            // 当前虚拟交付类型只有 BENEFIT，编码域为 member_benefit_rule.code；后续券 / 会员卡按 type 分流校验。
            // 只校验编码存在，不校验 ENABLE：交付物被禁用后的引用保护本期不做，履约发放时告警即可
            Zssert.checkNonNull(memberBenefitRuleMapper.selectOne(Wrappers.<MemberBenefitRule>lambdaQuery()
                            .eq(MemberBenefitRule::getCode, deliverCode)
                            .last("limit 1")),
                    ResultCode.INVALID_PARAMS, "交付编码[{}]对应的权益规则不存在", deliverCode);
        } else {
            deliverCode = "";
        }
        // updateById 忽略 null：由类型统一决定最终值，BENEFIT → PHYSICAL 时显式清空
        sku.setDeliverCode(deliverCode);

        // 履约方式声明必须落在商品类型允许的范围内（白名单由 Sku.ProductType 定义）；
        // 空集合表示不声明、按类型缺省；null 表示编辑时不修改
        if (sku.getDeliveryMethods() != null) {
            Zssert.check(finalType.getAvailableDeliveryTypes().containsAll(sku.getDeliveryMethodSet()),
                    ResultCode.INVALID_PARAMS, "商品类型[{}]不支持所声明的履约方式，可选：{}",
                    finalType.getDesc(), finalType.getAvailableDeliveryTypes());
        }

        if (sku.getId() == null) {
            if (sku.getCode() != null) {
                Zssert.check(count(Wrappers.<Sku>lambdaQuery()
                        .eq(Sku::getCode, sku.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "SKU编码[{}]已存在", sku.getCode());
            } else {
                sku.setCode(IdWorker.getIdStr(Sku.class));
            }
            if (sku.getPriority() == null) {
                sku.setPriority(0);
            }
            if (sku.getStatus() == null) {
                sku.setStatus(EnableEnum.ENABLE);
            }
            if (sku.getPrice() == null) {
                sku.setPrice(java.math.BigDecimal.ZERO);
            }
            sku.setCreator(req.getOperator().getOperatorName());
            sku.setCreatorId(req.getOperator().getOperatorId());
            sku.setModifier(req.getOperator().getOperatorName());
            sku.setModifierId(req.getOperator().getOperatorId());
            save(sku);
        } else {
            sku.setCode(exist.getCode());
            sku.setModifier(req.getOperator().getOperatorName());
            sku.setModifierId(req.getOperator().getOperatorId());
            if (MybatisPlusHelper.nonNullContent(sku, "id")) {
                updateById(sku);
            }
        }

        // 销售属性取值：ref 维度全量覆盖
        List<AttrRef> refs = Optional.ofNullable(req.getAttrs()).orElse(List.of()).stream()
                .filter(a -> a.getAttrId() != null)
                .map(a -> AttrRef.builder()
                        .attrId(a.getAttrId())
                        .attrCode(a.getAttrCode())
                        .attrName(a.getAttrName())
                        .attrValue(a.getAttrValue())
                        .build())
                .collect(Collectors.toList());
        attrRefService.replaceRefs(REF_TYPE_SKU, sku.getId(), refs, req.getOperator());

        // 附件：ref 维度全量覆盖（直接存 goods_attachment）；attachments 为 null 表示不修改，空数组表示清空
        if (req.getAttachments() != null) {
            attachmentService.replaceByRef(RefTypeEnum.SKU, sku.getId(), req.getAttachments(),
                    req.getOperator());
        }

        SkuDTO upserted = list(ListReq.builder().id(sku.getId()).needAttrs(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .sku(upserted)
                .build();
    }

    @Override
    public IPage<SkuDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Sku> wrapper = req.toQueryWrapper();
        IPage<Sku> page = page(PageConverter.toMybatis(req, Sku.class), wrapper);
        IPage<SkuDTO> res = page.convert(beanConverter::fromSku);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<SkuDTO> list(ListReq req) {
        QueryWrapper<Sku> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(Sku::getPriority).orderByAsc(Sku::getId);
        }
        List<SkuDTO> records = list(wrapper).stream()
                .map(beanConverter::fromSku)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<SkuDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Long> skuIds = records.stream().map(SkuDTO::getId).toList();
        // 销售属性取值：按需加载
        if (BooleanUtils.isTrue(req.getNeedAttrs())) {
            Map<Long, List<AttrRef>> refMap = attrRefService.listByRefs(REF_TYPE_SKU, skuIds);
            records.forEach(r -> {
                List<AttrRef> refs = refMap.getOrDefault(r.getId(), List.of());
                r.setAttrs(refs.stream()
                        .map(ar -> SkuService.SkuAttrValueDTO.builder()
                                .attrId(ar.getAttrId())
                                .attrCode(ar.getAttrCode())
                                .attrName(ar.getAttrName())
                                .attrValue(ar.getAttrValue())
                                .build())
                        .collect(Collectors.toList()));
            });
        }
        // 附件：按需加载
        if (BooleanUtils.isTrue(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments =
                    attachmentService.listByRefs(REF_TYPE_SKU, skuIds);
            records.forEach(e -> e.setAttachments(attachments.getOrDefault(e.getId(), List.of())));
        }
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Sku.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
