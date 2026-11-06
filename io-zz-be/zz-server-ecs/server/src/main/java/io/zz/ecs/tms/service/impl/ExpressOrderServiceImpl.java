package io.zz.ecs.tms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.tms.dao.ExpressOrderMapper;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.ecs.tms.event.inner.TmsEventCode;
import io.zz.ecs.tms.event.inner.payload.ExpressOrderUpsertedPayload;
import io.zz.ecs.tms.provider.LogisticsProvider;
import io.zz.ecs.tms.provider.LogisticsProviderRegistry;
import io.zz.ecs.tms.service.BeanConverter;
import io.zz.ecs.tms.service.LogisticsSupplierService;
import io.zz.ecs.tms.service.ExpressOrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 物流单维护：单号由后端生成且创建后不可变；供应商只存 ID，展示时批量回查档案。
 * <p>
 * 状态回填由 {@code ExpressOrderStatusSyncJob} 编排；本类只提供只读状态查询、发货取号 dispatch，
 * 所有写库动作都收敛到统一写入口 upsert，保证审计字段与变更事件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpressOrderServiceImpl extends ServiceImpl<ExpressOrderMapper, ExpressOrder> implements ExpressOrderService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final LogisticsSupplierService logisticsSupplierService;
    private final LogisticsProviderRegistry logisticsProviderRegistry;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ExpressOrder expressOrder = req.getExpressOrder();
        Zssert.checkNonNull(expressOrder, "物流单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于单号保持不可变与事件 oldValue
        ExpressOrderDTO exist = Optional.ofNullable(expressOrder.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (expressOrder.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "物流单不存在");
        }

        // 供应商有效性：新增必填；更新不传时沿用旧值，只校验本次传入的 ID
        Long supplierId = expressOrder.getSupplierId() != null
                ? expressOrder.getSupplierId()
                : (exist == null ? null : exist.getSupplierId());
        Zssert.checkNonNull(supplierId, ResultCode.INVALID_PARAMS, "物流供应商不能为空");
        if (expressOrder.getSupplierId() != null) {
            Zssert.check(!logisticsSupplierService.list(LogisticsSupplierService.ListReq.builder()
                            .id(expressOrder.getSupplierId())
                            .limitSize(1)
                            .build()).isEmpty(),
                    ResultCode.INVALID_PARAMS, "物流供应商[{}]不存在", expressOrder.getSupplierId());
        }

        boolean isChanged;
        if (expressOrder.getId() == null) {
            expressOrder.setExpressOrderNo(ExpressOrder.EXPRESS_ORDER_NO_PREFIX + IdWorker.getIdStr());
            expressOrder.setSupplierId(supplierId);
            if (expressOrder.getStatus() == null) {
                expressOrder.setStatus(ExpressOrder.Status.PENDING);
            }
            expressOrder.setCreator(req.getOperator().getOperatorName());
            expressOrder.setCreatorId(req.getOperator().getOperatorId());
            expressOrder.setModifier(req.getOperator().getOperatorName());
            expressOrder.setModifierId(req.getOperator().getOperatorId());
            if (expressOrder.getOrgId() == null) {
                expressOrder.setOrgId(req.getOperator().getOperatorOrgId());
                expressOrder.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(expressOrder);
        } else {
            // 单号创建后不可变
            expressOrder.setExpressOrderNo(exist.getExpressOrderNo());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(expressOrder, "id");
            expressOrder.setModifier(req.getOperator().getOperatorName());
            expressOrder.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(expressOrder);
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<ExpressOrder> nullUpdater = Wrappers.<ExpressOrder>update()
                        .eq("id", expressOrder.getId());
                req.getUpdateNullFields().forEach(field ->
                        nullUpdater.set(EntityColumnUtils.columnOf(ExpressOrder.class, field), null));
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        ExpressOrderDTO upserted = list(ListReq.builder().id(expressOrder.getId()).needSupplier(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(TmsEventCode.TMS_EXPRESS_ORDER_UPSERTED,
                    ExpressOrderUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .expressOrder(upserted)
                .build();
    }

    /**
     * 状态查询：按物流单回查供应商档案与适配器，只读调用承运商，不回写本地状态。
     * 回填由 {@code ExpressOrderStatusSyncJob} 直接调 provider 后走 upsert。
     */
    @Override
    public StatusDTO queryStatus(StatusReq req) {
        Zssert.checkNonNull(req, "状态查询请求不能为空");
        Zssert.checkNonNull(req.getExpressOrderId(), "物流单ID不能为空");
        ExpressOrderDTO expressOrder = list(ListReq.builder()
                        .id(req.getExpressOrderId())
                        .build())
                .stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        String trackingNo = StringUtils.isNotBlank(req.getTrackingNo())
                ? req.getTrackingNo() : expressOrder.getTrackingNo();
        Zssert.checkStringNotEmpty(trackingNo, ResultCode.INVALID_PARAMS,
                "物流单[{}]未维护承运商运单号", expressOrder.getExpressOrderNo());
        // 单独回查完整档案：assemble 为防止凭据外泄会清掉 ext，调用承运商必须使用完整档案
        LogisticsSupplier supplier = supplierOf(expressOrder.getSupplierId());

        LogisticsProvider provider = logisticsProviderRegistry.get(supplier.getType());
        LogisticsProvider.StatusResult result = provider.queryStatus(LogisticsProvider.StatusReq.builder()
                .supplier(supplier)
                .trackingNo(trackingNo)
                .orderId(expressOrder.getExpressOrderNo())
                .build());
        return StatusDTO.builder()
                .expressOrderId(expressOrder.getId())
                .expressOrderNo(expressOrder.getExpressOrderNo())
                .trackingNo(trackingNo)
                .supplierId(supplier.getId())
                .supplierType(supplier.getType())
                .localStatus(expressOrder.getStatus())
                .channelStatus(result.getStatus())
                .rawStatus(result.getRawStatus())
                .description(result.getDescription())
                .time(result.getTime())
                .build();
    }

    /**
     * 发货下单取号：provider 只负责向承运商取号，回写统一走 upsert 以保证审计字段与变更事件。
     * 本方法已开启事务，自调用的 upsert 与之同事务；渠道下单失败即整体回滚，不会留下半截状态。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO dispatch(DispatchReq req) {
        Zssert.checkNonNull(req, "发货请求不能为空");
        Zssert.checkNonNull(req.getExpressOrderId(), "物流单ID不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        ExpressOrderDTO expressOrder = list(ListReq.builder().id(req.getExpressOrderId()).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(StringUtils.isBlank(expressOrder.getTrackingNo()), ResultCode.INVALID_PARAMS,
                "物流单[{}]已发货(运单号 {})，请勿重复下单",
                expressOrder.getExpressOrderNo(), expressOrder.getTrackingNo());

        LogisticsSupplier supplier = supplierOf(expressOrder.getSupplierId());
        LogisticsProvider provider = logisticsProviderRegistry.get(supplier.getType());
        LogisticsProvider.CreateResult created = provider.createExpressOrder(
                LogisticsProvider.CreateReq.builder()
                        .supplier(supplier)
                        .expressOrder(expressOrder)
                        .build());
        Zssert.checkStringNotEmpty(created.getTrackingNo(), ResultCode.INVALID_PARAMS,
                "承运商下单成功但未返回运单号，物流单[{}]", expressOrder.getExpressOrderNo());

        // 自调用不走代理，但本方法已开启事务，upsert 的写入 / 审计 / 事件都在同一事务内
        return upsert(UpsertReq.builder()
                .expressOrder(ExpressOrder.builder()
                        .id(expressOrder.getId())
                        .trackingNo(created.getTrackingNo())
                        .status(ExpressOrder.Status.IN_TRANSIT)
                        .shipTime(LocalDateTime.now())
                        .build())
                .scene("发货下单取号")
                .operator(req.getOperator())
                .build());
    }

    /**
     * 回查完整供应商档案（含 ext 凭据），不走物流单装配的脱敏处理。
     */
    private LogisticsSupplier supplierOf(Long supplierId) {
        Zssert.checkNonNull(supplierId, "物流供应商ID不能为空");
        return logisticsSupplierService.list(LogisticsSupplierService.ListReq.builder()
                        .id(supplierId)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @Override
    public IPage<ExpressOrderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ExpressOrder> wrapper = req.toQueryWrapper();
        IPage<ExpressOrder> page = page(PageConverter.toMybatis(req, ExpressOrder.class), wrapper);

        IPage<ExpressOrderDTO> res = page.convert(beanConverter::fromExpressOrder);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<ExpressOrderDTO> list(ListReq req) {
        QueryWrapper<ExpressOrder> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<ExpressOrderDTO> records = list(wrapper).stream()
                .map(beanConverter::fromExpressOrder)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(ExpressOrder.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + 分组，禁止在循环里查库。
     */
    private void assemble(List<ExpressOrderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedSupplier())) {
            return;
        }
        Set<Long> supplierIds = records.stream()
                .map(ExpressOrder::getSupplierId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (CollectionUtils.isEmpty(supplierIds)) {
            return;
        }
        Map<Long, LogisticsSupplierService.LogisticsSupplierDTO> suppliers = logisticsSupplierService
                .list(LogisticsSupplierService.ListReq.builder()
                        .ids(supplierIds)
                        .limitSize(10000)
                        .build())
                .stream()
                .collect(Collectors.toMap(LogisticsSupplier::getId, e -> e, (a, b) -> a));
        // 供应商 ext 存承运商凭据（checkWord 等），不随物流单接口下发
        suppliers.values().forEach(e -> e.setExt(null));
        records.forEach(e -> e.setSupplier(suppliers.get(e.getSupplierId())));
    }
}
