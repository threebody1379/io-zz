package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.BrandMapper;
import io.zz.ecs.goods.dao.CategoryMapper;
import io.zz.ecs.goods.dao.SkuMapper;
import io.zz.ecs.goods.dao.SpuMapper;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.ecs.goods.entity.Brand;
import io.zz.ecs.goods.entity.Category;
import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.goods.entity.Spu;
import io.zz.ecs.goods.service.AttachmentService;
import io.zz.ecs.goods.service.AttrRefService;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.ecs.goods.service.SpuService;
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
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 商品 SPU 维护：编码唯一且创建后不可变；分类 / 品牌名称按 ID 冗余回填。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SpuServiceImpl extends ServiceImpl<SpuMapper, Spu> implements SpuService {

    private static final RefTypeEnum REF_TYPE_SPU = RefTypeEnum.SPU;

    private final BeanConverter beanConverter;
    private final CategoryMapper categoryMapper;
    private final BrandMapper brandMapper;
    private final SkuMapper skuMapper;
    private final AttachmentService attachmentService;
    private final AttrRefService attrRefService;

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

        // 分类 / 品牌名称冗余回填（同 SkuServiceImpl：查询父级后直接取名称）
        spu.setCategoryName(Optional.ofNullable(spu.getCategoryId())
                .map(categoryMapper::selectById)
                .map(Category::getName)
                .orElse(null));
        spu.setBrandName(Optional.ofNullable(spu.getBrandId())
                .map(brandMapper::selectById)
                .map(Brand::getName)
                .orElse(null));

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

        // 属性取值：ref 维度全量覆盖（SPU 维度，存于 goods_attr_ref）；attrs 为 null 表示不修改，空数组表示清空
        if (req.getAttrs() != null) {
            attrRefService.replaceRefs(REF_TYPE_SPU, spu.getId(), req.getAttrs(), req.getOperator());
        }

        // 附件：ref 维度全量覆盖（直接存 goods_attachment）；attachments 为 null 表示不修改，空数组表示清空
        if (req.getAttachments() != null) {
            attachmentService.replaceByRef(REF_TYPE_SPU, spu.getId(), req.getAttachments(),
                    req.getOperator());
        }

        SpuDTO upserted = list(ListReq.builder().id(spu.getId()).needAttrs(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .spu(upserted)
                .build();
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

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<SpuDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Long> spuIds = records.stream().map(SpuDTO::getId).toList();
        // 属性取值：按需加载
        if (BooleanUtils.isTrue(req.getNeedAttrs())) {
            Map<Long, List<AttrRef>> refMap = attrRefService.listByRefs(REF_TYPE_SPU, spuIds);
            records.forEach(r -> {
                List<AttrRef> refs = refMap.getOrDefault(r.getId(), List.of());
                r.setAttrs(refs.stream()
                        .map(ar -> SpuService.SpuAttrValueDTO.builder()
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
                    attachmentService.listByRefs(REF_TYPE_SPU, spuIds);
            records.forEach(e -> e.setAttachments(attachments.getOrDefault(e.getId(), List.of())));
        }
        // SKU：按需加载（按优先级升序，保持与 SKU 列表一致）
        if (BooleanUtils.isTrue(req.getNeedSku())) {
            Map<Long, List<Sku>> skuMap = skuMapper.selectList(Wrappers.<Sku>lambdaQuery()
                            .in(Sku::getSpuId, spuIds)
                            .orderByAsc(Sku::getPriority)
                            .orderByAsc(Sku::getId))
                    .stream()
                    .collect(Collectors.groupingBy(Sku::getSpuId));
            records.forEach(e -> e.setSkus(skuMap.getOrDefault(e.getId(), List.of()).stream()
                    .map(beanConverter::fromSpuSku)
                    .collect(Collectors.toList())));
        }
    }

}
