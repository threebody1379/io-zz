package io.zz.ecs.tms.provider.impl.mock;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.entity.config.ILogisticsProviderConfig;
import io.zz.ecs.tms.entity.config.MockConfig;
import io.zz.ecs.tms.provider.LogisticsProvider;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 模拟承运商适配器（{@link LogisticsSupplier.Type#MOCK}）：不请求外部网关，在内存中模拟
 * 「发货取号 → 运输中 → 已送达 → 终态」的状态流转，供本地联调与端到端测试使用。
 * <p>
 * 模拟运单只在进程内保存，重启即清空；{@code queryStatus / queryTrack} 遇到未登记的运单号会
 * 懒创建（以首次查询时刻为发货起点），因此手工建单填任意运单号也能配合
 * {@code ExpressOrderStatusSyncJob} 跑通状态回填闭环。
 * <p>
 * <b>仅本地 / 联调环境装配</b>：默认不装配，必须由 {@code tms.mock-provider.enabled=true} 显式开启
 * （生产环境务必关闭）。未装配时 MOCK 供应商在 {@code LogisticsProviderRegistry} 处报
 * 「暂未接入适配器」，而非悄悄退化为可用承运商。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "tms.mock-provider.enabled", havingValue = "true", matchIfMissing = false)
public class MockLogisticsProvider implements LogisticsProvider {

    /** 前两个阶段：发货即运输中，随后已送达；第 3 阶段起为配置终态 */
    private static final List<ExpressOrder.Status> STAGES = List.of(
            ExpressOrder.Status.IN_TRANSIT, ExpressOrder.Status.DELIVERED);
    /** 仅内存保存模拟运单，超过上限清理最早一批，避免本地长时间运行无限增长 */
    private static final int MAX_WAYBILLS = 5000;

    private final Map<String, MockWaybill> waybills = new ConcurrentHashMap<>();

    @Override
    public CreateResult createExpressOrder(CreateReq req) {
        MockConfig config = config(req.getSupplier());
        ExpressOrder order = req.getExpressOrder();
        Zssert.checkNonNull(order, "物流单不能为空");
        Zssert.checkStringNotEmpty(order.getExpressOrderNo(), "物流单号不能为空");

        String trackingNo = config.prefix() + IdWorker.getIdStr();
        register(trackingNo, trackingNo, config);
        log.info("mock createExpressOrder: expressOrderNo={}, trackingNo={}",
                order.getExpressOrderNo(), trackingNo);
        return CreateResult.builder()
                .trackingNo(trackingNo)
                .rawResponse(JsonUtil.toJsonString(Map.of(
                        "mock", true,
                        "trackingNo", trackingNo,
                        "orderId", order.getExpressOrderNo())))
                .build();
    }

    @Override
    public TrackResult queryTrack(TrackReq req) {
        MockConfig config = config(req.getSupplier());
        MockWaybill waybill = waybill(req.getTrackingNo(), req.getOrderId(), config);
        int stage = waybill.stage(LocalDateTime.now());

        List<TrackItem> items = new ArrayList<>();
        for (int i = 0; i <= stage; i++) {
            ExpressOrder.Status status = waybill.statusAt(i);
            items.add(TrackItem.builder()
                    .time(waybill.timeAt(i))
                    .status("MOCK_" + status.name())
                    .description("模拟" + status.getDesc())
                    .build());
        }
        return TrackResult.builder()
                .trackingNo(waybill.trackingNo)
                .items(items)
                .status(waybill.statusAt(stage))
                .build();
    }

    @Override
    public StatusResult queryStatus(StatusReq req) {
        MockConfig config = config(req.getSupplier());
        MockWaybill waybill = waybill(req.getTrackingNo(), req.getOrderId(), config);
        int stage = waybill.stage(LocalDateTime.now());
        ExpressOrder.Status status = waybill.statusAt(stage);
        log.info("mock queryStatus: trackingNo={}, stage={}, status={}", waybill.trackingNo, stage, status);
        return StatusResult.builder()
                .trackingNo(waybill.trackingNo)
                .status(status)
                .rawStatus("MOCK_" + status.name())
                .description("模拟" + status.getDesc())
                .time(waybill.timeAt(stage))
                .build();
    }

    @Override
    public void cancelExpressOrder(CancelReq req) {
        MockConfig config = config(req.getSupplier());
        waybill(req.getTrackingNo(), req.getOrderId(), config).cancel();
        log.info("mock cancelExpressOrder: trackingNo={}, orderId={}",
                req.getTrackingNo(), req.getOrderId());
    }

    // ------------------------------------------------------------------ 模拟运单

    /**
     * 按运单号（或客户订单号）取模拟运单；未登记时懒创建，第一次查询即视为已发货。
     */
    private MockWaybill waybill(String trackingNo, String orderId, MockConfig config) {
        String key = StringUtils.hasText(trackingNo) ? trackingNo : orderId;
        Zssert.checkStringNotEmpty(key, "运单号与客户订单号不能同时为空");
        MockWaybill exist = waybills.get(key);
        return exist != null ? exist : register(key, key, config);
    }

    private MockWaybill register(String key, String trackingNo, MockConfig config) {
        if (waybills.size() >= MAX_WAYBILLS) {
            waybills.entrySet().stream()
                    .sorted(Comparator.comparing((Map.Entry<String, MockWaybill> e) -> e.getValue().createdAt))
                    .limit(MAX_WAYBILLS / 4)
                    .forEach(e -> waybills.remove(e.getKey()));
        }
        return waybills.computeIfAbsent(key, k -> new MockWaybill(trackingNo, config));
    }

    private MockConfig config(LogisticsSupplier supplier) {
        Zssert.checkNonNull(supplier, "物流供应商不能为空");
        Zssert.check(supplier.getType() == LogisticsSupplier.Type.MOCK, ResultCode.INVALID_PARAMS,
                "模拟适配器不支持物流供应商类型[{}]", supplier.getType());
        ILogisticsProviderConfig typed = supplier.typedConfig();
        // ext 未配置时用默认参数，保证本地建档案后即可模拟发货
        MockConfig config = typed instanceof MockConfig mock ? mock : MockConfig.builder().build();
        config.check();
        return config;
    }

    private static class MockWaybill {

        private final String trackingNo;
        private final LocalDateTime createdAt;
        private final long stepSeconds;
        private final ExpressOrder.Status terminalStatus;
        private volatile boolean cancelled;

        private MockWaybill(String trackingNo, MockConfig config) {
            this.trackingNo = trackingNo;
            this.createdAt = LocalDateTime.now();
            this.stepSeconds = config.stepSeconds();
            this.terminalStatus = config.terminalStatus();
        }

        /** 自发货起经过的阶段数，封顶在终态 */
        private int stage(LocalDateTime now) {
            long elapsed = Math.max(0L, Duration.between(createdAt, now).getSeconds());
            return (int) Math.min(elapsed / stepSeconds, STAGES.size());
        }

        private ExpressOrder.Status statusAt(int stage) {
            if (cancelled) {
                return ExpressOrder.Status.CANCELLED;
            }
            return stage < STAGES.size() ? STAGES.get(stage) : terminalStatus;
        }

        private LocalDateTime timeAt(int stage) {
            return createdAt.plusSeconds((long) stage * stepSeconds);
        }

        private void cancel() {
            cancelled = true;
        }
    }
}
