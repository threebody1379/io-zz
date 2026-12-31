package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.SpuSkuMapper;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.goods.service.AttachmentService;
import io.zz.ecs.goods.service.AttrRefService;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.ecs.goods.service.SpuSkuService;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * SPU 销售 SKU 只读查询；写入统一由 {@code SpuServiceImpl#upsert} 维护绑定关系。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SpuSkuServiceImpl extends ServiceImpl<SpuSkuMapper, SpuSku> implements SpuSkuService {

    private static final RefTypeEnum REF_TYPE_SPU_SKU = RefTypeEnum.SPU_SKU;

    private final BeanConverter beanConverter;
    private final AttrRefService attrRefService;
    private final AttachmentService attachmentService;

    @Override
    public IPage<SpuSkuDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SpuSku> wrapper = req.toQueryWrapper();
        IPage<SpuSku> page = page(PageConverter.toMybatis(req, SpuSku.class), wrapper);
        IPage<SpuSkuDTO> res = page.convert(beanConverter::fromSpuSku);
        if (res.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<SpuSkuDTO> list(ListReq req) {
        QueryWrapper<SpuSku> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(SpuSku::getPriority).orderByAsc(SpuSku::getId);
        }
        List<SpuSkuDTO> records = list(wrapper).stream()
                .map(beanConverter::fromSpuSku)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /** 关联数据批量查 + groupingBy，禁止循环查库。 */
    private void assemble(List<SpuSkuDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Long> ids = records.stream().map(SpuSkuDTO::getId).toList();
        if (BooleanUtils.isTrue(req.getNeedAttrs())) {
            Map<Long, List<AttrRef>> refMap = attrRefService.listByRefs(REF_TYPE_SPU_SKU, ids);
            records.forEach(r -> r.setAttrs(refMap.getOrDefault(r.getId(), List.of()).stream()
                    .map(ar -> SpuSkuAttrValueDTO.builder()
                            .attrId(ar.getAttrId())
                            .attrCode(ar.getAttrCode())
                            .attrName(ar.getAttrName())
                            .attrValue(ar.getAttrValue())
                            .build())
                    .collect(Collectors.toList())));
        }
        if (BooleanUtils.isTrue(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments =
                    attachmentService.listByRefs(REF_TYPE_SPU_SKU, ids);
            records.forEach(e -> e.setAttachments(attachments.getOrDefault(e.getId(), List.of())));
        }
    }
}
