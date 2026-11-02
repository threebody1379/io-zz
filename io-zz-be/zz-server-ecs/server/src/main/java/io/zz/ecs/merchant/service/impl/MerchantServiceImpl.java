package io.zz.ecs.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.merchant.dao.MerchantMapper;
import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.event.inner.MerchantEventCode;
import io.zz.ecs.merchant.event.inner.payload.MerchantUpsertedPayload;
import io.zz.ecs.merchant.service.BeanConverter;
import io.zz.ecs.merchant.service.MerchantAttachmentService;
import io.zz.ecs.merchant.service.MerchantService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 商户 / 门店维护：编码唯一且创建后不可变，创建时留空由系统生成；附件按商户维度全量覆盖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MerchantServiceImpl extends ServiceImpl<MerchantMapper, Merchant> implements MerchantService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final MerchantAttachmentService merchantAttachmentService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Merchant merchant = req.getMerchant();
        Zssert.checkNonNull(merchant, "商户不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(merchant.getName(), "商户名称不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        MerchantDTO exist = Optional.ofNullable(merchant.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (merchant.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "商户不存在");
        }

        // 特性位：基于库中旧值叠加
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Merchant::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            merchant.setFeature(feature);
        }

        boolean isChanged;
        if (merchant.getId() == null) {
            // 编码：唯一且不可重复；创建时留空由系统生成（雪花 ID）
            if (StringUtils.isBlank(merchant.getCode())) {
                merchant.setCode(IdWorker.getIdStr(Merchant.class));
            } else {
                Zssert.check(count(Wrappers.<Merchant>lambdaQuery()
                                .eq(Merchant::getCode, merchant.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "商户编码[{}]已存在", merchant.getCode());
            }
            if (merchant.getPriority() == null) {
                merchant.setPriority(0);
            }
            if (merchant.getStatus() == null) {
                merchant.setStatus(EnableEnum.ENABLE);
            }
            merchant.setCreator(req.getOperator().getOperatorName());
            merchant.setCreatorId(req.getOperator().getOperatorId());
            merchant.setModifier(req.getOperator().getOperatorName());
            merchant.setModifierId(req.getOperator().getOperatorId());
            if (merchant.getOrgId() == null) {
                merchant.setOrgId(req.getOperator().getOperatorOrgId());
                merchant.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(merchant);
        } else {
            // 编码创建后不可变（线下支付渠道报文按编码透传门店号）
            merchant.setCode(exist.getCode());
            // 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(merchant, "id");
            merchant.setModifier(req.getOperator().getOperatorName());
            merchant.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(merchant);
        }

        // 附件：null 表示不修改，空列表表示清空
        if (req.getAttachments() != null) {
            merchantAttachmentService.replaceByMerchant(merchant.getId(), req.getAttachments(),
                    req.getOperator());
            isChanged = true;
        }

        MerchantDTO upserted = list(ListReq.builder().id(merchant.getId()).needAttachments(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(MerchantEventCode.MERCHANT_UPSERTED,
                    MerchantUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .merchant(upserted)
                .build();
    }

    @Override
    public IPage<MerchantDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Merchant> wrapper = req.toQueryWrapper();
        IPage<Merchant> page = page(PageConverter.toMybatis(req, Merchant.class), wrapper);

        IPage<MerchantDTO> res = page.convert(beanConverter::fromMerchant);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<MerchantDTO> list(ListReq req) {
        QueryWrapper<Merchant> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(Merchant::getPriority).orderByAsc(Merchant::getId);
        }
        List<MerchantDTO> records = list(wrapper).stream()
                .map(beanConverter::fromMerchant)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Merchant.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<MerchantDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedAttachments())) {
            return;
        }
        List<Long> merchantIds = records.stream().map(MerchantDTO::getId).toList();
        Map<Long, List<MerchantAttachment>> attachments =
                merchantAttachmentService.listByMerchantIds(merchantIds);
        records.forEach(e -> e.setAttachments(attachments.getOrDefault(e.getId(), List.of())));
    }
}
