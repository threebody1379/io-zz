package io.zz.ecs.tms.entity.config;

import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;

/**
 * 模拟承运商接入参数（MOCK），存在 {@code tms_supplier.ext} JSON 列：
 * <pre>
 * {"trackingNoPrefix":"MOCK","stepSeconds":300,"terminalStatus":"SIGNED"}
 * </pre>
 * 字段全部可省略（有默认值），本地建档案时 {@code ext} 传 {@code {}} 即可。
 * stepSeconds 默认与状态同步 job 的 300s 周期对齐，便于观察逐阶段推进；调小可快速跑到终态。
 * 仅用于本地联调，不产生真实运单，也不请求任何外部网关。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MockConfig implements ILogisticsProviderConfig {

    public static final String DEFAULT_PREFIX = "MOCK";
    public static final long DEFAULT_STEP_SECONDS = 300L;
    public static final long MAX_STEP_SECONDS = 86400L;

    /** 模拟运单号前缀 */
    private String trackingNoPrefix;
    /** 每个状态阶段持续秒数 */
    private Long stepSeconds;
    /** 终态：SIGNED / EXCEPTION / CANCELLED，用于模拟正常签收或异常场景 */
    private ExpressOrder.Status terminalStatus;

    @Override
    public void check() {
        long step = stepSeconds();
        Zssert.isTrue(step > 0 && step <= MAX_STEP_SECONDS,
                "模拟状态推进间隔(stepSeconds)必须在 1~86400 秒之间");
        ExpressOrder.Status terminal = terminalStatus();
        Zssert.isTrue(terminal == ExpressOrder.Status.SIGNED
                        || terminal == ExpressOrder.Status.EXCEPTION
                        || terminal == ExpressOrder.Status.CANCELLED,
                "模拟终态(terminalStatus)只支持 SIGNED / EXCEPTION / CANCELLED");
    }

    public String prefix() {
        return StringUtils.hasText(trackingNoPrefix) ? trackingNoPrefix : DEFAULT_PREFIX;
    }

    public long stepSeconds() {
        return stepSeconds == null ? DEFAULT_STEP_SECONDS : stepSeconds;
    }

    public ExpressOrder.Status terminalStatus() {
        return terminalStatus == null ? ExpressOrder.Status.SIGNED : terminalStatus;
    }
}
