package io.zz.wms.core.event.inner.handler;

import com.google.common.collect.MapDifference;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.mask.MaskType;
import io.zz.support.common.utils.LogSummaryUtils;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.wms.core.dao.LogMapper;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.domain.Log;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * core 域事件消费入口：主数据 / 冻结单的变更日志在消费侧写入。
 * <p>
 * 摘要由 {@link LogSummaryUtils} 对事件的 oldValue / newValue 做字段级 diff 后声明式生成，
 * 敏感字段先掩码再连同摘要写入 wms_log。LPN 数量变动由 wms_stock_record 承载，
 * 库存流水事件不重复记入 wms_log。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoreEventHandler {

    /** 框架字段 + 技术字段不参与业务 diff */
    private static final Set<String> IGNORE_KEYS = Stream.concat(
                    LogSummaryUtils.DEFAULT_IGNORE_FIELD_SET.stream(),
                    Set.of("id", "version", "tenantId", "feature", "ext").stream())
            .collect(Collectors.toSet());

    /** 快照中的敏感字段及掩码规则（日志不存明文） */
    private static final Map<String, MaskType> SENSITIVE_FIELDS = Map.of(
            "contactPhone", MaskType.MOBILE,
            "consigneePhone", MaskType.MOBILE);

    private final EventConsumer eventConsumer;
    private final LogMapper logMapper;

    private Map<Log.RefType, List<LogSummaryUtils.Maker<Map<String, Object>>>> makersByType = Map.of();

    public void onEvent(Event event, EventConsumer.Context context) {
        CoreUpsertedPayload payload = event.normalize(CoreUpsertedPayload.class);
        Log.RefType refType = parseRefType(payload.getRefType());
        if (refType == null || payload.getNewValue() == null) {
            return;
        }

        Map<String, Object> oldValue = toMap(payload.getOldValue());
        Map<String, Object> newValue = toMap(payload.getNewValue());
        MapDifference<String, Object> difference = LogSummaryUtils.diff(oldValue, newValue, IGNORE_KEYS, Set.of());
        if (difference.areEqual()) {
            return;
        }

        List<String> summaries = LogSummaryUtils.make(difference, oldValue, newValue,
                makersByType.getOrDefault(refType, List.of()));
        if (summaries.isEmpty()) {
            summaries = List.of(fallback(refType, oldValue, difference));
        }
        Long refId = payload.getRefId() == null ? asLong(newValue.get("id")) : payload.getRefId();
        writeLog(refType, refId, oldValue == null ? "CREATE" : "UPDATE",
                String.join("\n", summaries), payload);
    }

    private void writeLog(Log.RefType refType, Long refId, String action,
                          String summary, CoreUpsertedPayload payload) {
        logMapper.insert(Log.builder()
                .refType(refType)
                .refId(refId)
                .action(action)
                .summary(StringUtils.abbreviate(summary, 512))
                .oldValue(toMaskedJson(payload.getOldValue()))
                .newValue(toMaskedJson(payload.getNewValue()))
                .creator(payload.getOperator() == null ? null : payload.getOperator().getOperatorName())
                .creatorId(payload.getOperator() == null ? null : payload.getOperator().getOperatorId())
                .build());
    }

    private String toMaskedJson(Object value) {
        if (value == null) {
            return null;
        }
        Object tree = JsonUtil.convert(value, Object.class);
        maskSensitive(tree);
        return JsonUtil.toJsonString(tree);
    }

    @SuppressWarnings("unchecked")
    private void maskSensitive(Object node) {
        if (node instanceof Map<?, ?> rawMap) {
            Map<String, Object> map = (Map<String, Object>) rawMap;
            map.forEach((key, value) -> {
                MaskType maskType = SENSITIVE_FIELDS.get(key);
                if (maskType != null && value instanceof String raw && !raw.isEmpty()) {
                    map.put(key, maskType.mask(raw).getMasked());
                } else {
                    maskSensitive(value);
                }
            });
        } else if (node instanceof Iterable<?> iterable) {
            iterable.forEach(this::maskSensitive);
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(CoreEventCode.WAREHOUSE_UPSERTED, this::onEvent, "onEvent@CoreEventHandler");
        eventConsumer.registerHandler(CoreEventCode.ZONE_UPSERTED, this::onEvent, "onEvent@CoreEventHandler");
        eventConsumer.registerHandler(CoreEventCode.LOCATION_UPSERTED, this::onEvent, "onEvent@CoreEventHandler");
        eventConsumer.registerHandler(CoreEventCode.STOCK_POLICY_UPSERTED, this::onEvent, "onEvent@CoreEventHandler");
        eventConsumer.registerHandler(CoreEventCode.STOCK_FREEZE_UPSERTED, this::onEvent, "onEvent@CoreEventHandler");

        makersByType = Map.of(
                Log.RefType.WAREHOUSE, List.of(
                        insertMaker(Log.RefType.WAREHOUSE, "name"),
                        maker("code", "仓库编码"), maker("name", "仓库名称"),
                        maker("type", "仓库类型"), maker("province", "省份"),
                        maker("city", "城市"), maker("district", "区县"),
                        maker("address", "详细地址"), maker("contactName", "联系人"),
                        maker("status", "状态"), maker("remark", "备注")),
                Log.RefType.ZONE, List.of(
                        insertMaker(Log.RefType.ZONE, "name"),
                        maker("code", "库区编码"), maker("name", "库区名称"),
                        maker("warehouseName", "所属仓库"), maker("status", "状态"),
                        maker("remark", "备注")),
                Log.RefType.LOCATION, List.of(
                        insertMaker(Log.RefType.LOCATION, "name"),
                        maker("code", "库位编码"), maker("name", "库位名称"),
                        maker("type", "库位类型"), maker("warehouseName", "所属仓库"),
                        maker("zoneName", "所属库区"), maker("aisle", "巷道"),
                        maker("rack", "货架"), maker("level", "层位"),
                        maker("capacityQty", "容量上限"), maker("status", "状态"),
                        maker("remark", "备注")),
                Log.RefType.STOCK_POLICY, List.of(
                        insertMaker(Log.RefType.STOCK_POLICY, "skuName"),
                        maker("warehouseName", "所属仓库"), maker("skuCode", "SKU 编码"),
                        maker("skuName", "SKU 名称"), maker("safetyStock", "安全库存"),
                        maker("remark", "备注")),
                Log.RefType.STOCK_FREEZE, List.of(
                        insertMaker(Log.RefType.STOCK_FREEZE, "code"),
                        maker("code", "冻结单号"), maker("lpnCode", "LPN 号"),
                        maker("status", "冻结状态"), maker("freezeQty", "冻结数量"),
                        maker("releasedQty", "已解冻数量"), maker("reason", "原因"),
                        maker("relatedOrderNo", "关联单号"), maker("remark", "备注")),
                Log.RefType.INBOUND_ORDER, List.of(
                        insertMaker(Log.RefType.INBOUND_ORDER, "code"),
                        maker("code", "入库单号"), maker("inboundType", "入库类型"),
                        maker("status", "单据状态"), maker("warehouseName", "目标仓库"),
                        maker("sourceOrderType", "来源单据类型"), maker("sourceOrderNo", "来源单号"),
                        maker("partnerType", "往来方类型"), maker("partnerName", "往来方"),
                        maker("planDate", "计划到货时间"), maker("remark", "备注")),
                Log.RefType.OUTBOUND_ORDER, List.of(
                        insertMaker(Log.RefType.OUTBOUND_ORDER, "code"),
                        maker("code", "出库单号"), maker("outboundType", "出库类型"),
                        maker("status", "单据状态"), maker("warehouseName", "出库仓库"),
                        maker("sourceOrderNo", "来源单号"), maker("receiverType", "收货方类型"),
                        maker("receiverName", "收货方"), maker("waveId", "关联波次"),
                        maker("consignee", "收货人"), maker("consigneePhone", "收货人电话"),
                        maker("deliveryAddress", "收货地址"), maker("planDate", "计划发货时间"),
                        maker("remark", "备注")),
                Log.RefType.TRANSFER_ORDER, List.of(
                        insertMaker(Log.RefType.TRANSFER_ORDER, "code"),
                        maker("code", "调拨单号"), maker("transferType", "调拨类型"),
                        maker("status", "单据状态"), maker("fromWarehouseName", "调出仓"),
                        maker("toWarehouseName", "调入仓"), maker("sourceOrderNo", "来源单号"),
                        maker("planDate", "计划发运时间"), maker("shipTime", "调出确认时间"),
                        maker("receiveTime", "调入确认时间"), maker("remark", "备注")),
                Log.RefType.QUALITY_TASK, List.of(
                        insertMaker(Log.RefType.QUALITY_TASK, "code"),
                        maker("code", "质检任务号"), maker("sourceType", "质检来源"),
                        maker("sourceNo", "来源单号"), maker("warehouseName", "质检仓库"),
                        maker("lpnCode", "LPN 号"), maker("skuCode", "SKU 编码"),
                        maker("skuName", "SKU 名称"),                         maker("checkQty", "待检数量"),
                        maker("status", "流程状态"), maker("result", "最新检验结论"),
                        maker("closeType", "结案方式"), maker("round", "检验轮次"),
                        maker("freezeId", "关联冻结单"),
                        maker("inspector", "质检人"), maker("inspectTime", "质检时间"),
                        maker("remark", "备注")),
                Log.RefType.STOCK_CHECK, List.of(
                        insertMaker(Log.RefType.STOCK_CHECK, "code"),
                        maker("code", "盘点单号"), maker("checkType", "盘点类型"),
                        maker("scopeType", "盘点范围类型"), maker("scopeId", "盘点范围"),
                        maker("warehouseName", "盘点仓库"), maker("status", "单据状态"),
                        maker("recheckFlag", "是否复盘"), maker("remark", "备注"))
        );
    }

    private static LogSummaryUtils.Maker<Map<String, Object>> maker(String key, String name) {
        return LogSummaryUtils.SimpleMaker.<Map<String, Object>>builder()
                .key(key).name(name).reader(field(key)).build();
    }

    private static LogSummaryUtils.Maker<Map<String, Object>> insertMaker(Log.RefType refType, String nameKey) {
        return LogSummaryUtils.InsertMaker.<Map<String, Object>>builder()
                .key(nameKey).name(refType.getDesc()).reader(field(nameKey)).build();
    }

    private static Function<Map<String, Object>, String> field(String key) {
        return e -> Objects.toString(e.get(key), "");
    }

    private String fallback(Log.RefType refType, Map<String, Object> oldValue,
                            MapDifference<String, Object> difference) {
        if (oldValue == null) {
            return "创建" + refType.getDesc();
        }
        return "更新字段：" + Stream.of(
                        difference.entriesDiffering().keySet().stream(),
                        difference.entriesOnlyOnRight().keySet().stream(),
                        difference.entriesOnlyOnLeft().keySet().stream())
                .flatMap(Function.identity())
                .distinct().sorted()
                .collect(Collectors.joining("、"));
    }

    private Log.RefType parseRefType(String name) {
        if (StringUtils.isBlank(name)) {
            return null;
        }
        return Arrays.stream(Log.RefType.values())
                .filter(e -> e.name().equals(name))
                .findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object value) {
        return value == null ? null : (Map<String, Object>) JsonUtil.convert(value, Map.class);
    }

    private Long asLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && StringUtils.isNumeric(text)) {
            return Long.valueOf(text);
        }
        return null;
    }
}
