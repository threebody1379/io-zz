package io.zz.wms.core.event.inner.handler;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.infra.mcs.api.McsMsgApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockPolicy;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.StockPolicyService;
import io.zz.wms.core.service.StockRecordService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 安全库存预警：消费 STOCK_RECORD_CREATED，按流水涉及的仓库 + SKU 重新聚合 LPN 可用量，
 * 低于安全库存阈值时经 MCS 通知本次库存变动的操作人。
 * <p>
 * 预警只做通知，不参与库存分配 / 扣减（ADR-0009 不变量 #9）。同一仓库 + SKU 在低于阈值期间
 * 只发一次（Redis 去重，回升到阈值以上自动清除），避免连续流水造成通知风暴。
 * 事件消费框架会从事件头恢复租户上下文，LPN 聚合与策略查询均落在正确租户内。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StockShortageWarningHandler {

    /** 配置中心中的 MCS 消息规则码（规则决定渠道与模板） */
    private static final String RULE_CODE_KEY = "wms.stock.shortage.mcs.rule";
    private static final String ALERT_PREFIX = "wms:stock:shortage:";
    private static final Duration ALERT_TTL = Duration.ofHours(24);
    private static final String BIZ_TYPE = "WMS_STOCK_SHORTAGE";

    private final EventConsumer eventConsumer;
    private final StockPolicyService stockPolicyService;
    private final LpnMapper lpnMapper;
    private final StringRedisTemplate redisTemplate;
    private final ConfigClient configClient;
    private final McsMsgApi mcsMsgApi;

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(CoreEventCode.STOCK_RECORD_CREATED, this::onStockRecordCreated,
                "onStockRecordCreated@StockShortageWarningHandler");
    }

    public void onStockRecordCreated(Event event, EventConsumer.Context context) {
        CoreUpsertedPayload payload = event.normalize(CoreUpsertedPayload.class);
        StockRecordService.StockRecordDTO record = payload.getNewValue() instanceof StockRecordService.StockRecordDTO dto
                ? dto : JsonUtil.convert(payload.getNewValue(), StockRecordService.StockRecordDTO.class);
        if (record == null || record.getWarehouseId() == null || record.getSkuId() == null) {
            return;
        }

        List<StockPolicyService.StockPolicyDTO> policies = stockPolicyService.list(StockPolicyService.ListReq.builder()
                .warehouseId(record.getWarehouseId())
                .skuId(record.getSkuId())
                .limitSize(1)
                .build());
        if (policies.isEmpty()) {
            return;
        }
        StockPolicy policy = policies.get(0);
        BigDecimal safetyStock = policy.getSafetyStock() == null ? BigDecimal.ZERO : policy.getSafetyStock();
        BigDecimal available = availableQty(record.getWarehouseId(), record.getSkuId());
        String alertKey = ALERT_PREFIX + tenantId() + ":" + record.getWarehouseId() + ":" + record.getSkuId();

        if (available.compareTo(safetyStock) >= 0) {
            redisTemplate.delete(alertKey);
            return;
        }
        if (!Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(alertKey, "1", ALERT_TTL))) {
            return;
        }

        String ruleCode = configClient.getConfig(RULE_CODE_KEY, String.class);
        WebOperator operator = payload.getOperator();
        if (ruleCode == null || ruleCode.isBlank()
                || operator == null || operator.getOperatorId() == null) {
            redisTemplate.delete(alertKey);
            log.warn("[wms] 安全库存预警跳过：ruleCode 或操作人为空，warehouseId={}, skuId={}",
                    record.getWarehouseId(), record.getSkuId());
            return;
        }

        try {
            mcsMsgApi.send(McsMsgApi.SendReq.builder()
                    .ruleCode(ruleCode)
                    .accountId(operator.getOperatorId())
                    .params(Map.of(
                            "warehouseName", text(record.getWarehouseName()),
                            "skuName", text(record.getSkuName()),
                            "skuCode", text(record.getSkuCode()),
                            "availableQty", available.toPlainString(),
                            "safetyStock", safetyStock.toPlainString(),
                            "shortageQty", safetyStock.subtract(available).toPlainString()))
                    .bizType(BIZ_TYPE)
                    .bizNo(record.getWarehouseId() + ":" + record.getSkuId())
                    .build());
        } catch (Exception e) {
            redisTemplate.delete(alertKey);
            log.warn("[wms] 安全库存预警通知发送失败，warehouseId={}, skuId={}",
                    record.getWarehouseId(), record.getSkuId(), e);
        }
    }

    /** 仓库 + SKU 的当前可用量：以 LPN 为唯一真源实时聚合 */
    private BigDecimal availableQty(Long warehouseId, Long skuId) {
        SimpleStatHelper.StatReq statReq = SimpleStatHelper.StatReq.builder()
                .items(List.of(SimpleStatHelper.StatReqItem.builder()
                        .field("availableQty")
                        .statType(SimpleStatHelper.StatType.SUM)
                        .alias("available")
                        .build()))
                .build();
        Map<String, Object> row = SimpleStatHelper.simpleStat(Lpn.class, lpnMapper,
                Wrappers.<Lpn>query().eq("warehouse_id", warehouseId).eq("sku_id", skuId), statReq);
        Object value = row == null ? null : row.get("available");
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    private long tenantId() {
        return DataIsolationContext.getTenantOpt().map(t -> t.getTenantId()).orElse(0L);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
