package io.zz.ecs.tms.provider.impl.sf;

import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.ecs.tms.entity.config.ILogisticsProviderConfig;
import io.zz.ecs.tms.entity.config.SfConfig;
import io.zz.ecs.tms.provider.LogisticsProvider;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 顺丰速运适配器（{@link LogisticsSupplier.Type#SF}），对接顺丰丰桥速运类 API：
 * <ul>
 *     <li>{@code EXP_RECE_CREATE_ORDER} 下单取号，返回 waybillNoInfoList[0].waybillNo；</li>
 *     <li>{@code EXP_RECE_SEARCH_ROUTES} 路由查询，轨迹节点解析为 {@link TrackItem}，末节点映射为物流状态；</li>
 *     <li>{@code EXP_RECE_UPDATE_ORDER}（dealType=2）取消订单。</li>
 * </ul>
 * 网关为 form 提交 + MD5 数字签名，凭据从 {@code tms_supplier.ext} 读取（见 {@link SfConfig}）。
 * 适配器只读外部状态、不落库；状态回写由 Service 决定。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SfLogisticsProvider implements LogisticsProvider {

    private static final String SVC_CREATE_ORDER = "EXP_RECE_CREATE_ORDER";
    private static final String SVC_SEARCH_ROUTES = "EXP_RECE_SEARCH_ROUTES";
    private static final String SVC_UPDATE_ORDER = "EXP_RECE_UPDATE_ORDER";
    private static final String API_SUCCESS_CODE = "A1000";
    private static final DateTimeFormatter SF_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SfHttpClient httpClient;

    @Override
    public CreateResult createExpressOrder(CreateReq req) {
        SfConfig config = config(req.getSupplier());
        ExpressOrder expressOrder = req.getExpressOrder();
        Zssert.checkNonNull(expressOrder, "物流单不能为空");
        Zssert.checkStringNotEmpty(expressOrder.getExpressOrderNo(), "物流单号不能为空");
        Zssert.checkStringNotEmpty(expressOrder.getSenderAddress(), "发货地址不能为空");
        Zssert.checkStringNotEmpty(expressOrder.getSenderPhone(), "发货电话不能为空");
        Zssert.checkStringNotEmpty(expressOrder.getReceiverAddress(), "收货地址不能为空");
        Zssert.checkStringNotEmpty(expressOrder.getReceiverPhone(), "收货电话不能为空");

        int quantity = expressOrder.getQuantity() == null || expressOrder.getQuantity() <= 0
                ? 1 : expressOrder.getQuantity();
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("language", "zh-CN");
        // 客户订单号用本系统物流单号，保证唯一且可在取消 / 查单时原样回传
        msg.put("orderId", expressOrder.getExpressOrderNo());
        msg.put("expressTypeId", config.expressTypeId());
        msg.put("payMethod", config.payMethod());
        if (StringUtils.hasText(config.getMonthlyCard())) {
            msg.put("monthlyCard", config.getMonthlyCard());
        }
        msg.put("parcelQty", quantity);
        if (expressOrder.getWeight() != null) {
            msg.put("totalWeight", expressOrder.getWeight());
        }
        // 物流单暂无商品明细，按件数占位；接入订单明细后按实际货品替换
        msg.put("cargoDetails", List.of(Map.of(
                "name", "商品",
                "count", quantity,
                "unit", "件")));
        msg.put("contactInfoList", List.of(
                contact(1, expressOrder.getSenderName(), expressOrder.getSenderPhone(), expressOrder.getSenderAddress()),
                contact(2, expressOrder.getReceiverName(), expressOrder.getReceiverPhone(), expressOrder.getReceiverAddress())));
        msg.put("isDocall", 1);

        Map<String, Object> data = invoke(config, SVC_CREATE_ORDER, msg, "下单取号");
        List<Map<String, Object>> waybills = asMaps(data.get("waybillNoInfoList"));
        String trackingNo = waybills.isEmpty() ? null : str(waybills.get(0), "waybillNo");
        Zssert.checkStringNotEmpty(trackingNo, ResultCode.INVALID_PARAMS,
                "顺丰下单成功但未返回运单号，物流单[{}]", expressOrder.getExpressOrderNo());
        log.info("sf createExpressOrder: expressOrderNo={}, trackingNo={}", expressOrder.getExpressOrderNo(), trackingNo);
        return CreateResult.builder()
                .trackingNo(trackingNo)
                .rawResponse(JsonUtil.toJsonString(data))
                .build();
    }

    @Override
    public TrackResult queryTrack(TrackReq req) {
        Map<String, Object> data = routes(req.getSupplier(), req.getTrackingNo(), req.getOrderId());
        List<TrackItem> items = parseRoutes(data);
        TrackItem last = items.isEmpty() ? null : items.get(items.size() - 1);
        log.info("sf queryTrack: trackingNo={}, nodes={}", req.getTrackingNo(), items.size());
        return TrackResult.builder()
                .trackingNo(StringUtils.hasText(req.getTrackingNo()) ? req.getTrackingNo() : mailNo(data))
                .items(items)
                .status(last == null ? ExpressOrder.Status.PENDING
                        : toStatus(last.getStatus(), last.getDescription()))
                .build();
    }

    @Override
    public StatusResult queryStatus(StatusReq req) {
        Map<String, Object> data = routes(req.getSupplier(), req.getTrackingNo(), req.getOrderId());
        List<TrackItem> items = parseRoutes(data);
        TrackItem last = items.isEmpty() ? null : items.get(items.size() - 1);
        StatusResult result = StatusResult.builder()
                .trackingNo(StringUtils.hasText(req.getTrackingNo()) ? req.getTrackingNo() : mailNo(data))
                // 无路由节点表示承运商尚无轨迹，按待发货处理，不猜测其它状态
                .status(last == null ? ExpressOrder.Status.PENDING
                        : toStatus(last.getStatus(), last.getDescription()))
                .rawStatus(last == null ? null : last.getStatus())
                .description(last == null ? null : last.getDescription())
                .time(last == null ? null : last.getTime())
                .build();
        log.info("sf queryStatus: trackingNo={}, status={}, rawStatus={}",
                result.getTrackingNo(), result.getStatus(), result.getRawStatus());
        return result;
    }

    @Override
    public void cancelExpressOrder(CancelReq req) {
        SfConfig config = config(req.getSupplier());
        Zssert.checkStringNotEmpty(req.getOrderId(), "取消运单缺少客户订单号");
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("dealType", 2);
        msg.put("language", "zh-CN");
        msg.put("orderId", req.getOrderId());
        msg.put("waybillNoInfoList", List.of());
        invoke(config, SVC_UPDATE_ORDER, msg, "取消订单");
        log.info("sf cancelExpressOrder: orderId={}, trackingNo={}", req.getOrderId(), req.getTrackingNo());
    }

    // ------------------------------------------------------------------ 网关

    /**
     * 路由查询：有运单号按运单号查（trackingType=1），否则用客户订单号（trackingType=2）。
     * 顺丰按订单号查询时仍使用 trackingNumber 列表承载号码，签约版本如有差异只需改这里。
     */
    private Map<String, Object> routes(LogisticsSupplier supplier, String trackingNo, String orderId) {
        SfConfig config = config(supplier);
        String number = StringUtils.hasText(trackingNo) ? trackingNo : orderId;
        Zssert.checkStringNotEmpty(number, "运单号与客户订单号不能同时为空");
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("language", "zh-CN");
        msg.put("trackingType", StringUtils.hasText(trackingNo) ? 1 : 2);
        msg.put("trackingNumber", List.of(number));
        msg.put("methodType", 1);
        if (StringUtils.hasText(config.getPhoneLast4())) {
            msg.put("checkPhoneNo", config.getPhoneLast4());
        }
        return invoke(config, SVC_SEARCH_ROUTES, msg, "路由查询");
    }

    /**
     * 统一调用：签名 → form 提交 → 平台级 / 业务级错误判定 → 返回 apiResultData.msgData。
     */
    private Map<String, Object> invoke(SfConfig config, String serviceCode,
                                       Map<String, Object> msgData, String action) {
        String msgDataJson = JsonUtil.toJsonString(msgData);
        String timestamp = String.valueOf(System.currentTimeMillis());
        String digest = SfSigner.msgDigest(msgDataJson, timestamp, config.getCheckWord());
        String form = SfSigner.form(config, serviceCode, timestamp, digest, msgDataJson);

        SfHttpClient.Response response = httpClient.postForm(config.endpoint(), form);
        Zssert.check(response.isOk(), ResultCode.NETWORK_FAILURE,
                "顺丰{}请求失败: HTTP {}", action, response.status());

        Map<String, Object> root;
        try {
            root = JsonUtil.toMap(response.body());
        } catch (Exception e) {
            throw ResultCode.NETWORK_FAILURE.toException("顺丰{}响应格式异常: {}", action, e.getMessage());
        }
        String resultCode = str(root, "apiResultCode");
        Zssert.check(API_SUCCESS_CODE.equals(resultCode), ResultCode.NETWORK_FAILURE,
                "顺丰{}调用失败[{}]: {}", action, resultCode, str(root, "apiErrorMsg"));

        String apiResultData = str(root, "apiResultData");
        Zssert.checkStringNotEmpty(apiResultData, ResultCode.NETWORK_FAILURE,
                "顺丰{}响应缺少 apiResultData", action);
        Map<String, Object> result;
        try {
            result = JsonUtil.toMap(apiResultData);
        } catch (Exception e) {
            throw ResultCode.NETWORK_FAILURE.toException("顺丰{}业务报文格式异常: {}", action, e.getMessage());
        }
        boolean success = Boolean.parseBoolean(String.valueOf(result.get("success")));
        Zssert.check(success, ResultCode.INVALID_PARAMS,
                "顺丰{}失败[{}]: {}", action, str(result, "errorCode"), str(result, "errorMsg"));
        return asMap(result.get("msgData"));
    }

    private SfConfig config(LogisticsSupplier supplier) {
        Zssert.checkNonNull(supplier, "物流供应商不能为空");
        Zssert.check(supplier.getType() == LogisticsSupplier.Type.SF, ResultCode.INVALID_PARAMS,
                "顺丰适配器不支持物流供应商类型[{}]", supplier.getType());
        // 由 Type.configClass 决定反序列化目标，适配器不硬编码配置类
        ILogisticsProviderConfig typed = supplier.typedConfig();
        Zssert.checkNonNull(typed, "顺丰接入参数未配置");
        Zssert.check(typed instanceof SfConfig, ResultCode.INVALID_PARAMS, "顺丰接入参数类型不匹配");
        SfConfig config = (SfConfig) typed;
        config.check();
        return config;
    }

    private Map<String, Object> contact(int type, String name, String phone, String address) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("contactType", type);
        item.put("country", "CN");
        item.put("contact", Optional.ofNullable(name).orElse(""));
        item.put("tel", Optional.ofNullable(phone).orElse(""));
        item.put("address", Optional.ofNullable(address).orElse(""));
        return item;
    }

    // ------------------------------------------------------------------ 归一化

    private List<TrackItem> parseRoutes(Map<String, Object> data) {
        List<Map<String, Object>> resps = asMaps(data.get("routeResps"));
        return resps.stream()
                .flatMap(e -> asMaps(e.get("routes")).stream())
                .map(this::toTrackItem)
                .sorted(Comparator.comparing(TrackItem::getTime,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private TrackItem toTrackItem(Map<String, Object> node) {
        String remark = Optional.ofNullable(str(node, "remark")).orElse(str(node, "opName"));
        return TrackItem.builder()
                .time(parseTime(str(node, "acceptTime")))
                .status(Optional.ofNullable(str(node, "opCode")).orElse(remark))
                .description(Optional.ofNullable(remark).orElse(str(node, "acceptAddress")))
                .build();
    }

    /**
     * 顺丰路由节点 → 本系统物流状态。优先按节点描述关键字判断，兼容不同签约版本的 opCode；
     * 80 是顺丰通用的「已签收」编码，作为描述缺失时的兜底。
     */
    private ExpressOrder.Status toStatus(String raw, String description) {
        String text = Optional.ofNullable(description).orElse("")
                + Optional.ofNullable(raw).orElse("");
        if ("80".equals(raw) || text.contains("签收")) {
            return ExpressOrder.Status.SIGNED;
        }
        if (text.contains("退回") || text.contains("异常") || text.contains("拒收")
                || text.contains("滞留")) {
            return ExpressOrder.Status.EXCEPTION;
        }
        if (text.contains("取消")) {
            return ExpressOrder.Status.CANCELLED;
        }
        if (text.contains("妥投") || text.contains("已送达")) {
            return ExpressOrder.Status.DELIVERED;
        }
        return ExpressOrder.Status.IN_TRANSIT;
    }

    private LocalDateTime parseTime(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (DateTimeParseException e) {
            try {
                return LocalDateTime.parse(value, SF_TIME);
            } catch (DateTimeParseException ex) {
                log.warn("sf route time parse failed: {}", value);
                return null;
            }
        }
    }

    private String mailNo(Map<String, Object> data) {
        List<Map<String, Object>> resps = asMaps(data.get("routeResps"));
        return resps.isEmpty() ? null : str(resps.get(0), "mailNo");
    }

    private String str(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private Map<String, Object> asMap(Object value) {
        if (value instanceof String text && StringUtils.hasText(text)) {
            // 部分签约版本把 msgData 再包一层 JSON 字符串
            try {
                return JsonUtil.toMap(text);
            } catch (Exception e) {
                log.warn("sf msgData parse failed");
                return Map.of();
            }
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(String.valueOf(k), v));
            return result;
        }
        return Map.of();
    }

    private List<Map<String, Object>> asMaps(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?>) {
                result.add(asMap(item));
            }
        }
        return result;
    }
}
