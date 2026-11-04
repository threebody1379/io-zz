package io.zz.ecs.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.merchant.dao.MerchantMapper;
import io.zz.ecs.merchant.dao.MerchantStoreMapper;
import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.entity.MerchantStore;
import io.zz.ecs.merchant.event.inner.MerchantEventCode;
import io.zz.ecs.merchant.event.inner.payload.MerchantStoreUpsertedPayload;
import io.zz.ecs.merchant.service.BeanConverter;
import io.zz.ecs.merchant.service.MerchantAttachmentService;
import io.zz.ecs.merchant.service.MerchantStoreService;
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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 门店档案维护：一商户多门店；门店编码（渠道门店号）唯一且创建后不可变，归属商户同样不可变。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MerchantStoreServiceImpl extends ServiceImpl<MerchantStoreMapper, MerchantStore> implements MerchantStoreService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final MerchantAttachmentService merchantAttachmentService;
    private final MerchantMapper merchantMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MerchantStore store = req.getStore();
        Zssert.checkNonNull(store, "门店不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(store.getName(), "门店名称不能为空");
        Zssert.checkNonNull(store.getMerchantId(), "归属商户不能为空");

        // 商户必须存在且未停用；门店组织归属随商户带入
        Merchant merchant = Optional.ofNullable(store.getMerchantId())
                .map(merchantMapper::selectById).orElse(null);
        Zssert.checkNonNull(merchant, ResultCode.ENTITY_NOT_FOUND, "商户不存在");
        Zssert.check(!Objects.equals(EnableEnum.DISABLE, merchant.getStatus()),
                ResultCode.INVALID_PARAMS, "商户[{}]已停用", merchant.getName());

        // 旧值：用于特性位叠加、归属不可变校验与事件 oldValue
        MerchantStoreDTO exist = Optional.ofNullable(store.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (store.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "门店不存在");
        }

        // 特性位：基于库中旧值叠加
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(MerchantStore::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            store.setFeature(feature);
        }

        boolean isChanged;
        if (store.getId() == null) {
            // 门店编码：唯一且不可重复；创建时留空由系统生成（雪花 ID）
            if (StringUtils.isBlank(store.getCode())) {
                store.setCode(IdWorker.getIdStr(MerchantStore.class));
            } else {
                Zssert.check(count(Wrappers.<MerchantStore>lambdaQuery()
                                .eq(MerchantStore::getCode, store.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "门店编码[{}]已存在", store.getCode());
            }
            if (store.getPriority() == null) {
                store.setPriority(0);
            }
            if (store.getStatus() == null) {
                store.setStatus(EnableEnum.ENABLE);
            }
            if (store.getOrgId() == null) {
                store.setOrgId(merchant.getOrgId());
                store.setOrgName(merchant.getOrgName());
            }
            store.setCreator(req.getOperator().getOperatorName());
            store.setCreatorId(req.getOperator().getOperatorId());
            store.setModifier(req.getOperator().getOperatorName());
            store.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(store);
        } else {
            // 门店编码（支付渠道门店号）与归属商户创建后均不可变
            store.setCode(exist.getCode());
            store.setMerchantId(exist.getMerchantId());
            // 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(store, "id");
            store.setModifier(req.getOperator().getOperatorName());
            store.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(store);
        }

        // 门店附件（refType=STORE）：null 表示不修改，空列表表示清空（不影响商户级证照附件）
        if (req.getAttachments() != null) {
            merchantAttachmentService.replaceByRef(MerchantAttachment.RefType.STORE, store.getId(),
                    req.getAttachments(), req.getOperator());
            isChanged = true;
        }

        MerchantStoreDTO upserted = list(ListReq.builder()
                        .id(store.getId())
                        .needAttachments(true)
                        .needMerchant(true)
                        .build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(MerchantEventCode.MERCHANT_STORE_UPSERTED,
                    MerchantStoreUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .store(upserted)
                .build();
    }

    @Override
    public IPage<MerchantStoreDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MerchantStore> wrapper = req.toQueryWrapper();
        IPage<MerchantStore> page = page(PageConverter.toMybatis(req, MerchantStore.class), wrapper);

        IPage<MerchantStoreDTO> res = page.convert(beanConverter::fromMerchantStore);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<MerchantStoreDTO> list(ListReq req) {
        QueryWrapper<MerchantStore> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(MerchantStore::getPriority).orderByAsc(MerchantStore::getId);
        }
        List<MerchantStoreDTO> records = list(wrapper).stream()
                .map(beanConverter::fromMerchantStore)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MerchantStore.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<MerchantStoreDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (BooleanUtils.isTrue(req.getNeedAttachments())) {
            List<Long> storeIds = records.stream().map(MerchantStoreDTO::getId).toList();
            Map<Long, List<MerchantAttachment>> attachments =
                    merchantAttachmentService.listByRefs(MerchantAttachment.RefType.STORE, storeIds);
            records.forEach(e -> e.setAttachments(attachments.getOrDefault(e.getId(), List.of())));
        }
        if (BooleanUtils.isTrue(req.getNeedMerchant())) {
            Set<Long> merchantIds = records.stream()
                    .map(MerchantStore::getMerchantId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!merchantIds.isEmpty()) {
                Map<Long, String> merchantNames = merchantMapper.selectList(
                                Wrappers.<Merchant>lambdaQuery().in(Merchant::getId, merchantIds)
                                        .last("limit 10000"))
                        .stream()
                        .collect(Collectors.toMap(Merchant::getId, Merchant::getName, (a, b) -> a));
                records.forEach(e -> e.setMerchantName(merchantNames.get(e.getMerchantId())));
            }
        }
    }
}
