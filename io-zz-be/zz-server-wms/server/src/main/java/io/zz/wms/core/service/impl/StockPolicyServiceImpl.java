package io.zz.wms.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockPolicyMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.StockPolicy;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.StockPolicyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockPolicyServiceImpl extends ServiceImpl<StockPolicyMapper, StockPolicy> implements StockPolicyService {

    private static final Set<String> NULLABLE_FIELDS = Set.of("remark");

    private final BeanConverter beanConverter;
    private final WarehouseMapper warehouseMapper;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        StockPolicy policy = req.getStockPolicy();
        Zssert.checkNonNull(policy, "库存策略不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(policy.getWarehouseId(), ResultCode.INVALID_PARAMS, "仓库不能为空");
        Zssert.checkNonNull(policy.getSkuId(), ResultCode.INVALID_PARAMS, "SKU 不能为空");
        Zssert.checkStringNotEmpty(policy.getSkuCode(), ResultCode.INVALID_PARAMS, "SKU 编码不能为空");
        BigDecimal safetyStock = Optional.ofNullable(policy.getSafetyStock()).orElse(BigDecimal.ZERO);
        Zssert.check(safetyStock.compareTo(BigDecimal.ZERO) >= 0,
                ResultCode.INVALID_PARAMS, "安全库存不能为负数");
        policy.setSafetyStock(safetyStock);

        StockPolicyDTO exist = policy.getId() == null ? null
                : list(ListReq.builder().id(policy.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(policy.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "库存策略不存在");
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(policy, "id", "version");
        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        boolean nullPayload = !nullFields.isEmpty();

        Warehouse warehouse = warehouseMapper.selectById(policy.getWarehouseId());
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        policy.setWarehouseName(warehouse.getName());

        boolean isChanged;
        if (exist == null) {
            Zssert.check(count(Wrappers.<StockPolicy>lambdaQuery()
                            .eq(StockPolicy::getWarehouseId, policy.getWarehouseId())
                            .eq(StockPolicy::getSkuId, policy.getSkuId())) == 0,
                    ResultCode.INVALID_PARAMS, "该仓库已配置此 SKU 的安全库存");
            policy.setVersion(null);
            policy.setCreator(req.getOperator().getOperatorName());
            policy.setCreatorId(req.getOperator().getOperatorId());
            policy.setModifier(req.getOperator().getOperatorName());
            policy.setModifierId(req.getOperator().getOperatorId());
            try {
                save(policy);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("该仓库已配置此 SKU 的安全库存");
            }
            isChanged = true;
        } else {
            Zssert.checkNonNull(policy.getVersion(), ResultCode.INVALID_PARAMS,
                    "更新库存策略必须携带version（列表/详情返回的版本号）");
            Zssert.check(Objects.equals(policy.getWarehouseId(), exist.getWarehouseId())
                            && Objects.equals(policy.getSkuId(), exist.getSkuId()),
                    ResultCode.INVALID_PARAMS, "库存策略的仓库与 SKU 不可修改");
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<StockPolicy>lambdaUpdate()
                        .eq(StockPolicy::getId, policy.getId())
                        .eq(StockPolicy::getVersion, policy.getVersion())
                        .set(StockPolicy::getVersion, policy.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "库存策略已被他人修改，请刷新后重试");
            }
            policy.setVersion(null);
            policy.setModifier(req.getOperator().getOperatorName());
            policy.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(policy);
            if (nullPayload) {
                UpdateWrapper<StockPolicy> nullUpdater = Wrappers.<StockPolicy>update().eq("id", policy.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(StockPolicy.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        StockPolicyDTO upserted = list(ListReq.builder().id(policy.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged && !Objects.equals(exist, upserted)) {
            eventProducer.send(CoreEventCode.STOCK_POLICY_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.STOCK_POLICY.name())
                    .refId(upserted.getId())
                    .newValue(upserted).oldValue(exist).operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().stockPolicy(upserted).build();
    }

    @Override
    public IPage<StockPolicyDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, StockPolicy.class), req.toQueryWrapper())
                .convert(beanConverter::fromStockPolicy);
    }

    @Override
    public List<StockPolicyDTO> list(ListReq req) {
        QueryWrapper<StockPolicy> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromStockPolicy).toList();
    }
}
