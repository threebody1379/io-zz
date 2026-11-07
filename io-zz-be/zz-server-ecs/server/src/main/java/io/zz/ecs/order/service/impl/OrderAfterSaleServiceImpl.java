package io.zz.ecs.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.order.dao.OrderAfterSaleItemMapper;
import io.zz.ecs.order.dao.OrderAfterSaleMapper;
import io.zz.ecs.order.dao.OrderItemMapper;
import io.zz.ecs.order.dao.OrderMapper;
import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.event.inner.OrderEventCode;
import io.zz.ecs.order.event.inner.payload.OrderAfterSaleUpsertedPayload;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.BeanConverter;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 售后中心：主表只承载售后级汇总（申请件数 / 退款金额），金额事实来源是明细（order_after_sale_item）。
 * <p>
 * 退款金额 / 实际退款 / 物流 / 换货信息由退款与换货动作回写，本服务在 upsert 时只做：
 * 状态机 CAS 校验、明细小计汇总、明细落库。金额计算（每行 refundAmount）由动作侧或前端传入，
 * 这里只做汇总，不重算单价 × 数量（明细已经是申请时快照）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderAfterSaleServiceImpl extends ServiceImpl<OrderAfterSaleMapper, OrderAfterSale>
        implements OrderAfterSaleService {

    private final ApplicationContext applicationContext;
    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final OrderAfterSaleItemMapper afterSaleItemMapper;
    private final OrderLogService orderLogService;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        OrderAfterSale afterSale = req.getAfterSale();
        Zssert.checkNonNull(afterSale, "售后单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        AfterSaleDTO exist = Optional.ofNullable(afterSale.getId())
                .map(e -> list(ListReq.builder().id(e).needItems(true).build())
                        .stream().findFirst().orElse(null))
                .orElse(null);
        if (afterSale.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "售后单不存在");
            // 终态售后（已拒绝 / 已完成 / 已关闭）不再接受任何变更
            Zssert.check(!Optional.ofNullable(exist.getStatus()).map(OrderAfterSale.Status::isFinal).orElse(false),
                    ResultCode.INVALID_PARAMS, "售后单[{}]已终态，不能修改", exist.getAfterSaleNo());
        }

        // 特性位：基于库中旧值叠加
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(OrderAfterSale::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            afterSale.setFeature(feature);
        }

        // 明细：汇总申请件数 / 退款金额；外键（afterSaleId / 订单外键）不可改
        if (req.getItems() != null) {
            Zssert.checkNotEmpty(req.getItems(), "售后明细不能为空");
            int applyQuantity = req.getItems().stream()
                    .mapToInt(e -> Optional.ofNullable(e.getQuantity()).orElse(0))
                    .sum();
            BigDecimal refundAmount = req.getItems().stream()
                    .map(e -> Optional.ofNullable(e.getRefundAmount()).orElse(BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            afterSale.setApplyQuantity(applyQuantity);
            // 换货单无退款金额（发新货），退款类以明细汇总为准
            if (afterSale.getType() != OrderAfterSale.Type.EXCHANGE) {
                afterSale.setRefundAmount(refundAmount);
            }
        }

        if (afterSale.getId() == null) {
            // 建单：必须挂靠订单与明细；单号 / 状态由后端生成
            Zssert.checkNonNull(afterSale.getOrderId(), "关联订单不能为空");
            Zssert.checkNonNull(afterSale.getType(), "售后类型不能为空");
            Zssert.checkNotEmpty(req.getItems(), "售后明细不能为空");
            // 退款金额不能由前端任意给定：与订单实付 / 已退 / 在途占用及行实付对齐
            checkRefundable(afterSale, req.getItems());
            if (StringUtils.isBlank(afterSale.getAfterSaleNo())) {
                afterSale.setAfterSaleNo(OrderAfterSale.AFTER_SALE_NO_PREFIX + IdWorker.getIdStr());
            } else {
                Zssert.check(count(Wrappers.<OrderAfterSale>lambdaQuery()
                                .eq(OrderAfterSale::getAfterSaleNo, afterSale.getAfterSaleNo())) == 0,
                        ResultCode.INVALID_PARAMS, "售后单号[{}]已存在", afterSale.getAfterSaleNo());
            }
            afterSale.setStatus(OrderAfterSale.Status.APPLYING);
            afterSale.setReasonType(Objects.requireNonNullElse(afterSale.getReasonType(),
                    OrderAfterSale.ReasonType.OTHER));
            afterSale.setActualRefundAmount(BigDecimal.ZERO);
            afterSale.setApplyTime(Objects.requireNonNullElseGet(afterSale.getApplyTime(), LocalDateTime::now));
            afterSale.setImages(Optional.ofNullable(afterSale.getImages()).orElse(List.of()));
        } else {
            // 创建后不可变：单号 / 订单 / 会员 / 商户 / 门店 / 类型
            afterSale.setAfterSaleNo(exist.getAfterSaleNo());
            afterSale.setOrderId(exist.getOrderId());
            afterSale.setOrderNo(exist.getOrderNo());
            afterSale.setMemberId(exist.getMemberId());
            afterSale.setMerchantId(exist.getMerchantId());
            afterSale.setStoreId(exist.getStoreId());
            afterSale.setType(exist.getType());
            // 实际退款 / 退款单号 / 物流 / 换货信息只由退款与换货动作回写，不接受管理端直接改
            afterSale.setActualRefundAmount(exist.getActualRefundAmount());
            afterSale.setRefundNo(exist.getRefundNo());

            // 状态机 CAS：状态变更时，新状态必须可由旧状态到达（新状态的来源集合包含旧状态）
            if (afterSale.getStatus() != null && afterSale.getStatus() != exist.getStatus()) {
                Zssert.check(Optional.ofNullable(exist.getStatus())
                                .map(old -> afterSale.getStatus().getPrev().contains(old)).orElse(false),
                        ResultCode.INVALID_PARAMS, "售后单[{}]状态[{}]不能流转到[{}]",
                        exist.getAfterSaleNo(), exist.getStatus(), afterSale.getStatus());
            }
        }

        boolean isChanged;
        if (afterSale.getId() == null) {
            afterSale.setCreator(req.getOperator().getOperatorName());
            afterSale.setCreatorId(req.getOperator().getOperatorId());
            afterSale.setModifier(req.getOperator().getOperatorName());
            afterSale.setModifierId(req.getOperator().getOperatorId());
            if (afterSale.getOrgId() == null) {
                afterSale.setOrgId(req.getOperator().getOperatorOrgId());
                afterSale.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(afterSale);
        } else {
            // 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(afterSale, "id");
            afterSale.setModifier(req.getOperator().getOperatorName());
            afterSale.setModifierId(req.getOperator().getOperatorId());
            // 状态流转下沉为 DB 级 CAS：应用层 getPrev 校验基于快照，挡不住并发推进 / 重复投递
            isChanged = nonNullContent && update(afterSale, Wrappers.<OrderAfterSale>lambdaUpdate()
                    .eq(OrderAfterSale::getId, afterSale.getId())
                    .eq(afterSale.getStatus() != null && afterSale.getStatus() != exist.getStatus(),
                            OrderAfterSale::getStatus, exist.getStatus()));
        }

        // 明细落库：insert / update 分两批，外键不可改，售后单号随主表快照
        if (req.getItems() != null) {
            List<OrderAfterSaleItem> inserts = req.getItems().stream()
                    .filter(e -> e.getId() == null)
                    .map(e -> e.toBuilder()
                            .afterSaleId(afterSale.getId())
                            .afterSaleNo(afterSale.getAfterSaleNo())
                            .orderId(afterSale.getOrderId())
                            .orderNo(afterSale.getOrderNo())
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build())
                    .collect(Collectors.toList());
            if (!inserts.isEmpty()) {
                afterSaleItemMapper.insert(inserts);
                isChanged = true;
            }
            List<OrderAfterSaleItem> updates = req.getItems().stream()
                    .filter(e -> e.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getAfterSaleId() == null, ResultCode.INVALID_PARAMS, "售后明细所属售后单不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());
            if (!updates.isEmpty()) {
                afterSaleItemMapper.updateById(updates);
                isChanged = true;
            }
        }

        AfterSaleDTO upserted = list(ListReq.builder()
                        .id(afterSale.getId())
                        .needItems(true)
                        .build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 售后单日志归属售后单（AFTER_SALE + 售后单ID），orderId / orderNo 仍填关联订单便于串联；
            // 动作处理器可指定语义动作（审核 / 寄回 / 换货发货等）与摘要，未指定时退化为新建 / 信息变更
            OrderLog.Action logAction = Optional.ofNullable(req.getLogAction())
                    .orElse(exist == null ? OrderLog.Action.CREATE : OrderLog.Action.UPDATE);
            String logContent = Optional.ofNullable(req.getLogContent())
                    .filter(StringUtils::isNotBlank)
                    .orElseGet(() -> exist == null
                            ? "申请售后[" + upserted.getAfterSaleNo() + "]，状态 " + upserted.getStatus()
                            : "售后单[" + upserted.getAfterSaleNo() + "]变更，状态 " + exist.getStatus()
                            + " → " + upserted.getStatus());
            recordAfterSaleLog(upserted, logAction, logContent, req.getOperator());
            eventProducer.send(OrderEventCode.ORDER_AFTER_SALE_UPSERTED, OrderAfterSaleUpsertedPayload.builder()
                    .newValue(upserted)
                    .oldValue(Optional.ofNullable(exist).map(beanConverter::fromAfterSale).orElse(null))
                    .build());
        }
        return UpsertDTO.builder()
                .afterSale(upserted)
                .build();
    }

    /**
     * 建单校验：退款金额不接受前端任意给定，必须与订单实付、已退、在途售后占用及行实付对齐。
     * 换货单不发退款，只校验明细归属与数量。
     */
    private void checkRefundable(OrderAfterSale afterSale, List<OrderAfterSaleItem> items) {
        Order order = orderMapper.selectById(afterSale.getOrderId());
        Zssert.checkNonNull(order, ResultCode.ENTITY_NOT_FOUND, "关联订单不存在");

        Set<Long> itemIds = items.stream()
                .map(OrderAfterSaleItem::getOrderItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Zssert.check(itemIds.size() == items.size(), ResultCode.INVALID_PARAMS, "售后明细必须关联订单行");
        Map<Long, OrderItem> itemMap = itemIds.isEmpty() ? Map.of()
                : orderItemMapper.selectList(Wrappers.<OrderItem>lambdaQuery()
                        .in(OrderItem::getId, itemIds)).stream()
                .collect(Collectors.toMap(OrderItem::getId, e -> e));
        BigDecimal lineLimit = BigDecimal.ZERO;
        for (OrderAfterSaleItem item : items) {
            OrderItem origin = itemMap.get(item.getOrderItemId());
            Zssert.checkNonNull(origin, ResultCode.INVALID_PARAMS, "售后明细关联的订单行不存在");
            Zssert.check(Objects.equals(origin.getOrderId(), order.getId()),
                    ResultCode.INVALID_PARAMS, "售后明细不属于该订单");
            int quantity = Optional.ofNullable(item.getQuantity()).orElse(0);
            Zssert.check(quantity > 0 && quantity <= Optional.ofNullable(origin.getQuantity()).orElse(0),
                    ResultCode.INVALID_PARAMS, "售后数量超过订单行购买数量");
            BigDecimal linePaid = Optional.ofNullable(origin.getPayAmount()).orElse(BigDecimal.ZERO);
            BigDecimal lineRefund = Optional.ofNullable(item.getRefundAmount()).orElse(BigDecimal.ZERO);
            Zssert.check(lineRefund.signum() >= 0 && lineRefund.compareTo(linePaid) <= 0,
                    ResultCode.INVALID_PARAMS, "行退款金额超过该行实付金额");
            lineLimit = lineLimit.add(linePaid);
        }

        if (afterSale.getType() == OrderAfterSale.Type.EXCHANGE) {
            return;
        }
        BigDecimal paid = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO);
        BigDecimal refunded = Optional.ofNullable(order.getRefundAmount()).orElse(BigDecimal.ZERO);
        BigDecimal inFlight = lambdaQuery()
                .eq(OrderAfterSale::getOrderId, order.getId())
                .last("limit 10000")
                .list().stream()
                .filter(e -> !e.getStatus().isFinal())
                .map(e -> Optional.ofNullable(e.getRefundAmount()).orElse(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal refundable = paid.subtract(refunded).subtract(inFlight).min(lineLimit);
        BigDecimal apply = Optional.ofNullable(afterSale.getRefundAmount()).orElse(BigDecimal.ZERO);
        Zssert.check(apply.signum() >= 0 && apply.compareTo(refundable) <= 0,
                ResultCode.INVALID_PARAMS,
                "申请退款金额[" + apply + "]超过可退金额[" + refundable + "]");
    }

    /**
     * 动作统一入口：加载售后单后按 Action 取对应处理器，处理器共用同一个 ProcessContext。
     * <p>
     * 所有动作在同一个事务内执行，处理器抛错整体回滚（事件默认在事务提交后发送）；
     * 建单（APPLY）尚无售后单可加载，不预加载。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public OrderAfterSaleProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        OrderAfterSaleProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        AfterSaleDTO afterSale = action.isLoadAfterSale() ? requireAfterSale(req.getId(), req.getAfterSaleNo()) : null;
        OrderAfterSaleProcessor processor = applicationContext.getBean(action.getProcessor());
        return processor.process(OrderAfterSaleProcessor.ProcessContext.builder()
                .action(action)
                .afterSale(afterSale)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
    }

    /**
     * 按 ID 或售后单号加载售后单（含明细），id 优先：两个条件同时传时若都拼进查询会取交集。
     */
    private AfterSaleDTO requireAfterSale(Long id, String afterSaleNo) {
        Zssert.isTrue(id != null || StringUtils.isNotBlank(afterSaleNo), "售后单ID与售后单号不能同时为空");
        return list(ListReq.builder()
                        .id(id)
                        .afterSaleNo(id == null ? afterSaleNo : null)
                        .needItems(true)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("售后单不存在"));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void completeRefund(Long afterSaleId, BigDecimal actualRefundAmount, String refundNo, WebOperator operator) {
        OrderAfterSale exist = getById(afterSaleId);
        if (exist == null) {
            return;
        }
        // 幂等：已终态的售后单不再回写
        if (Optional.ofNullable(exist.getStatus()).map(OrderAfterSale.Status::isFinal).orElse(false)) {
            return;
        }
        Zssert.check(exist.getStatus() == OrderAfterSale.Status.REFUNDING,
                ResultCode.INVALID_PARAMS, "售后单[{}]状态[{}]不能回写退款完成",
                exist.getAfterSaleNo(), exist.getStatus());

        // actualRefundAmount 是支付侧累计成功退款的权威值：只增不减，乱序 / 重复事件不会回退
        BigDecimal current = Optional.ofNullable(exist.getActualRefundAmount()).orElse(BigDecimal.ZERO);
        BigDecimal actual = Optional.ofNullable(actualRefundAmount).orElse(BigDecimal.ZERO).max(current);
        String newRefundNo = Optional.ofNullable(refundNo).filter(StringUtils::isNotBlank)
                .orElse(exist.getRefundNo());
        if (actual.compareTo(current) == 0 && Objects.equals(newRefundNo, exist.getRefundNo())) {
            return;
        }
        AfterSaleDTO oldValue = beanConverter.fromAfterSale(exist);

        // 分次退款（定金 + 尾款）未收齐时保持 REFUNDING，收齐申请金额后才完成
        BigDecimal requested = Optional.ofNullable(exist.getRefundAmount()).orElse(BigDecimal.ZERO);
        boolean finished = actual.compareTo(requested) >= 0;
        exist.setActualRefundAmount(actual);
        exist.setRefundNo(newRefundNo);
        if (finished) {
            exist.setStatus(OrderAfterSale.Status.COMPLETED);
            exist.setFinishTime(LocalDateTime.now());
        }
        exist.setModifier(operator.getOperatorName());
        exist.setModifierId(operator.getOperatorId());
        // DB 级 CAS：状态仍为 REFUNDING 且累计实退只增不减，防止并发 / 乱序事件用较小值覆盖已完成的回写
        boolean updated = update(exist, Wrappers.<OrderAfterSale>lambdaUpdate()
                .eq(OrderAfterSale::getId, afterSaleId)
                .eq(OrderAfterSale::getStatus, OrderAfterSale.Status.REFUNDING)
                .le(OrderAfterSale::getActualRefundAmount, actual));
        if (!updated) {
            return;
        }

        if (finished) {
            recordAfterSaleLog(exist, OrderLog.Action.REFUND,
                    "售后退款完成[" + exist.getAfterSaleNo() + "]，实际退款 "
                            + actual.toPlainString() + " 元，退款单 " + newRefundNo,
                    operator);
        }
        AfterSaleDTO newValue = list(ListReq.builder().id(afterSaleId).needItems(true).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        eventProducer.send(OrderEventCode.ORDER_AFTER_SALE_UPSERTED, OrderAfterSaleUpsertedPayload.builder()
                .newValue(newValue)
                .oldValue(oldValue)
                .build());
    }

    /**
     * 售后单操作日志（append-only）：归属 AFTER_SALE + 售后单ID，关联订单字段冗余。
     * <p>
     * 售后单状态与订单状态不同，fromStatus / toStatus 留空，状态变化写在 content 里。
     */
    private void recordAfterSaleLog(OrderAfterSale afterSale, OrderLog.Action action,
                                    String content, WebOperator operator) {
        orderLogService.record(OrderLogService.RecordReq.builder()
                .refType(OrderLog.RefType.AFTER_SALE)
                .refId(afterSale.getId())
                .orderId(afterSale.getOrderId())
                .orderNo(afterSale.getOrderNo())
                .action(action)
                .content(content)
                .operator(operator)
                .build());
    }

    @Override
    public IPage<AfterSaleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<OrderAfterSale> wrapper = req.toQueryWrapper();
        IPage<OrderAfterSale> page = page(PageConverter.toMybatis(req, OrderAfterSale.class), wrapper);

        IPage<AfterSaleDTO> res = page.convert(beanConverter::fromAfterSale);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<AfterSaleDTO> list(ListReq req) {
        QueryWrapper<OrderAfterSale> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            // 售后默认按申请时间倒序，同秒内按 id 倒序，保证分页稳定
            wrapper.lambda().orderByDesc(OrderAfterSale::getApplyTime).orderByDesc(OrderAfterSale::getId);
        }
        List<AfterSaleDTO> records = list(wrapper).stream()
                .map(beanConverter::fromAfterSale)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(OrderAfterSale.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据批量查 + groupingBy，禁止循环查库；needItems=true 时按售后单ID一次 IN 回查明细。
     */
    private void assemble(List<AfterSaleDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedItems())) {
            return;
        }
        List<Long> afterSaleIds = records.stream().map(AfterSaleDTO::getId).toList();
        Map<Long, List<OrderAfterSaleItem>> items = afterSaleItemMapper.selectList(Wrappers.<OrderAfterSaleItem>lambdaQuery()
                        .in(OrderAfterSaleItem::getAfterSaleId, afterSaleIds)
                        .last("limit 10000")
                        .orderByAsc(OrderAfterSaleItem::getId))
                .stream()
                .collect(Collectors.groupingBy(OrderAfterSaleItem::getAfterSaleId));
        records.forEach(e -> e.setItems(items.getOrDefault(e.getId(), List.of())));
    }
}
