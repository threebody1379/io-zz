package io.zz.gateway.sentinel;

import com.alibaba.csp.sentinel.adapter.gateway.common.SentinelGatewayConstants;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayParamFlowItem;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import io.zz.gateway.config.GatewayProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 加载内置兜底的限流与熔断规则。
 * <p>
 * 规则优先来自 Nacos 数据源（{@code spring.cloud.sentinel.datasource.*}），数据源的首次拉取发生在
 * {@code SmartInitializingSingleton} 阶段，早于 {@link ApplicationRunner}。因此这里只在对应资源
 * 尚无任何规则时才加载兜底规则；之后数据源的每次推送都会覆盖兜底规则。
 * 这样既保证 Nacos 不可用时网关仍有阈值，又不会出现兜底规则反过来盖掉线上配置。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GatewaySentinelRuleInitializer implements ApplicationRunner {

    private final GatewayProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        GatewayProperties.Sentinel sentinel = properties.getSentinel();
        if (!sentinel.isDefaultRulesEnabled()) {
            log.info("sentinel 内置兜底规则已关闭，规则完全由数据源下发");
            return;
        }

        if (GatewayRuleManager.getRules().isEmpty()) {
            Set<GatewayFlowRule> flowRules = sentinel.getFlow().stream()
                    .flatMap(rule -> toGatewayFlowRules(rule).stream())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            GatewayRuleManager.loadRules(flowRules);
            log.info("已加载 sentinel 兜底限流规则, size = {}", flowRules.size());
        }

        if (DegradeRuleManager.getRules().isEmpty()) {
            List<DegradeRule> degradeRules = sentinel.getDegrade().stream()
                    .map(this::toDegradeRule)
                    .toList();
            DegradeRuleManager.loadRules(degradeRules);
            log.info("已加载 sentinel 兜底熔断规则, size = {}", degradeRules.size());
        }
    }

    /**
     * 路由维度限流：resource 取 routeId。
     * <p>
     * Sentinel 的语义是：配置了 paramItem 时 {@code GatewayFlowRule.count} 表示"每个参数值"的阈值，
     * 而不是整条路由的总阈值；所以"总 QPS"与"单 IP QPS"必须拆成两条规则，不能合并成一条。
     */
    private List<GatewayFlowRule> toGatewayFlowRules(GatewayProperties.FlowRule rule) {
        GatewayFlowRule total = new GatewayFlowRule(rule.getResource())
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(rule.getQps())
                .setIntervalSec(rule.getIntervalSec());
        if (rule.getClientIpQps() <= 0) {
            return List.of(total);
        }
        GatewayFlowRule perClientIp = new GatewayFlowRule(rule.getResource())
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(rule.getClientIpQps())
                .setIntervalSec(rule.getIntervalSec())
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_CLIENT_IP));
        return List.of(total, perClientIp);
    }

    /**
     * 慢调用比例熔断：资源名与流控规则一致，均为 routeId
     */
    private DegradeRule toDegradeRule(GatewayProperties.DegradeRule rule) {
        return new DegradeRule(rule.getResource())
                .setGrade(RuleConstant.DEGRADE_GRADE_RT)
                .setCount(rule.getSlowRatioThreshold())
                .setSlowRatioThreshold(rule.getSlowRatio())
                .setMinRequestAmount(rule.getMinRequestAmount())
                .setStatIntervalMs(rule.getStatIntervalSec() * 1000)
                .setTimeWindow(rule.getTimeWindow());
    }
}
