package io.zz.ecs.tms.job;

import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.provider.LogisticsProvider;
import io.zz.ecs.tms.provider.LogisticsProviderRegistry;
import io.zz.ecs.tms.service.ExpressOrderService;
import io.zz.ecs.tms.service.LogisticsSupplierService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 快递单状态同步任务：直接查未完结的快递单 → 调承运商 provider 查询状态 → 通过 upsert 回填。
 * <p>
 * 编排就在本 job 内，不再经 Service 的同步方法：provider 查询在事务外，写回调用另一个 Bean 的
 * upsert（事务生效），因此审计字段与 {@code tms-express-order-upserted} 事件都齐全。
 * 单条失败只记日志，不影响整批；分布式锁保证多实例同时只有一个在跑。
 * <p>
 * 状态未变不会写库，但下轮仍会重复查询承运商；单量大时可加 last_sync_time 或 JobContext 游标节流。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpressOrderStatusSyncJob {

    /** 单次巡检处理上限，与项目其它 job 保持一致 */
    private static final int BATCH_SIZE = 200;
    /** 未完结状态：已签收 / 已取消 / 异常单不再查渠道 */
    private static final Set<ExpressOrder.Status> UNFINISHED_STATUSES = EnumSet.of(
            ExpressOrder.Status.PENDING, ExpressOrder.Status.IN_TRANSIT, ExpressOrder.Status.DELIVERED);
    /** 本地终态 / 异常态：不被渠道状态覆盖，需人工处理 */
    private static final Set<ExpressOrder.Status> TERMINAL_STATUSES = EnumSet.of(
            ExpressOrder.Status.SIGNED, ExpressOrder.Status.CANCELLED, ExpressOrder.Status.EXCEPTION);
    /** 正常流转顺序：渠道状态只能前进，不能倒退 */
    private static final Map<ExpressOrder.Status, Integer> FLOW_ORDER = Map.of(
            ExpressOrder.Status.PENDING, 0,
            ExpressOrder.Status.IN_TRANSIT, 1,
            ExpressOrder.Status.DELIVERED, 2,
            ExpressOrder.Status.SIGNED, 3);

    private final ExpressOrderService expressOrderService;
    private final LogisticsSupplierService logisticsSupplierService;
    private final LogisticsProviderRegistry logisticsProviderRegistry;

    @JobWatcher(name = "tms-express-order-status-sync", fixedDelay = 300, initialDelay = 120,
            lockLeaseTime = 600, timeUnit = TimeUnit.SECONDS)
    public JobResult syncStatus() {
        // 1) 直接查询未完结的快递单
        List<ExpressOrderService.ExpressOrderDTO> orders = expressOrderService.list(
                ExpressOrderService.ListReq.builder()
                        .statuses(UNFINISHED_STATUSES)
                        .orderByAsc(List.of(ExpressOrder::getId))
                        .limitSize(BATCH_SIZE)
                        .build());

        // 供应商需含 ext 接入凭据，批量回查一次，禁止在循环里查库
        Map<Long, LogisticsSupplierService.LogisticsSupplierDTO> suppliers = suppliersOf(orders);

        int synced = 0;
        int skipped = 0;
        int failed = 0;
        for (ExpressOrderService.ExpressOrderDTO order : orders) {
            // 未维护承运商运单号时无法查询，跳过等补录后再同步
            if (StringUtils.isBlank(order.getTrackingNo())) {
                skipped++;
                continue;
            }
            try {
                LogisticsSupplier supplier = suppliers.get(order.getSupplierId());
                if (supplier == null) {
                    skipped++;
                    log.warn("快递单状态同步跳过: 供应商不存在, expressOrderNo={}", order.getExpressOrderNo());
                    continue;
                }
                // 2) 通过 provider 查询承运商状态
                LogisticsProvider provider = logisticsProviderRegistry.get(supplier.getType());
                LogisticsProvider.StatusResult channel = provider.queryStatus(
                        LogisticsProvider.StatusReq.builder()
                                .supplier(supplier)
                                .trackingNo(order.getTrackingNo())
                                .orderId(order.getExpressOrderNo())
                                .build());
                String blockReason = blockReason(order.getStatus(), channel.getStatus());
                if (blockReason != null) {
                    skipped++;
                    continue;
                }
                // 3) 通过 upsert 回填快递单状态
                expressOrderService.upsert(ExpressOrderService.UpsertReq.builder()
                        .expressOrder(ExpressOrder.builder()
                                .id(order.getId())
                                .status(channel.getStatus())
                                .build())
                        .scene("定时同步物流状态")
                        .operator(WebOperator.SYS)
                        .build());
                synced++;
            } catch (Exception e) {
                failed++;
                log.warn("快递单状态同步失败: expressOrderNo={}", order.getExpressOrderNo(), e);
            }
        }
        log.info("快递单状态同步完成: synced={}, skipped={}, failed={}, total={}",
                synced, skipped, failed, orders.size());
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("synced", synced, "skipped", skipped,
                        "failed", failed, "total", orders.size()))
                .build();
    }

    /**
     * 批量回查供应商档案：这里保留完整 ext（内含承运商凭据），不经过物流单装配的脱敏处理。
     */
    private Map<Long, LogisticsSupplierService.LogisticsSupplierDTO> suppliersOf(
            List<ExpressOrderService.ExpressOrderDTO> orders) {
        Set<Long> supplierIds = orders.stream()
                .map(ExpressOrder::getSupplierId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (supplierIds.isEmpty()) {
            return Map.of();
        }
        return logisticsSupplierService.list(LogisticsSupplierService.ListReq.builder()
                        .ids(supplierIds)
                        .limitSize(10000)
                        .build())
                .stream()
                .collect(Collectors.toMap(LogisticsSupplier::getId, e -> e, (a, b) -> a));
    }

    /**
     * 返回不可回写的原因；null 表示允许回写。
     * 规则：本地终态/异常态不被覆盖、渠道无轨迹(PENDING)不回写、正常流转只允许前进、
     * 签收/取消/异常属于渠道终态可直接落地。
     */
    private static String blockReason(ExpressOrder.Status local, ExpressOrder.Status channel) {
        if (channel == null) {
            return "承运商未返回状态";
        }
        if (channel == local) {
            return "状态未变";
        }
        if (local != null && TERMINAL_STATUSES.contains(local)) {
            return "本地为终态/异常态，需人工处理";
        }
        if (channel == ExpressOrder.Status.PENDING) {
            return "承运商暂无轨迹";
        }
        if (channel == ExpressOrder.Status.SIGNED || channel == ExpressOrder.Status.CANCELLED
                || channel == ExpressOrder.Status.EXCEPTION) {
            return null;
        }
        return FLOW_ORDER.getOrDefault(channel, 0) > FLOW_ORDER.getOrDefault(local, 0)
                ? null : "不允许状态回退";
    }
}
