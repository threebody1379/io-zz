package io.zz.gateway.sentinel;

import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.datasource.nacos.NacosDataSource;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.nacos.api.PropertyKeyConst;
import io.zz.gateway.config.GatewayProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * 把 Sentinel 的网关流控规则与熔断规则接入 Nacos，改规则无需重启网关。
 * <p>
 * 没有走 {@code spring.cloud.sentinel.datasource.*} 那套配置：它由
 * {@code spring-cloud-starter-alibaba-sentinel} 处理，而该 starter 会传递
 * {@code sentinel-spring-webmvc-v6x-adapter}，与 WebFlux 网关冲突，因此这里直接用
 * {@link NacosDataSource} 注册到 {@link GatewayRuleManager} / {@link DegradeRuleManager}。
 * <p>
 * 注册发生在 {@code @PostConstruct}，早于加载内置兜底规则的 {@code ApplicationRunner}；
 * Nacos 不可用或 dataId 不存在时只记录告警，内置兜底规则会自动顶上。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GatewaySentinelNacosDataSource {

    private final GatewayProperties properties;
    private final ObjectMapper objectMapper;

    @PostConstruct
    public void register() {
        GatewayProperties.Datasource datasource = properties.getSentinel().getDatasource();
        if (!datasource.isEnabled() || !StringUtils.hasText(datasource.getServerAddr())) {
            log.info("sentinel Nacos 规则源未启用，仅使用内置兜底规则");
            return;
        }
        Properties nacosProperties = buildNacosProperties(datasource);
        registerFlowRules(nacosProperties, datasource);
        registerDegradeRules(nacosProperties, datasource);
    }

    private void registerFlowRules(Properties nacosProperties, GatewayProperties.Datasource datasource) {
        try {
            NacosDataSource<Set<GatewayFlowRule>> dataSource = new NacosDataSource<>(
                    nacosProperties, datasource.getGroupId(), datasource.getFlowDataId(),
                    source -> objectMapper.readValue(source, new TypeReference<Set<GatewayFlowRule>>() {
                    }));
            GatewayRuleManager.register2Property(dataSource.getProperty());
            // NacosDataSource 内部吞掉连接异常，这里无法同步判断是否真的拉到了规则，
            // 因此措辞只表示"数据源已注册"：真正没拉到时由兜底规则顶上
            log.info("sentinel 流控规则已注册 Nacos 数据源, dataId = {}, group = {}, Nacos 不可用时回退内置兜底规则",
                    datasource.getFlowDataId(), datasource.getGroupId());
        } catch (Exception e) {
            // 不能因为 Nacos 不可用就阻断网关启动，这里失败后由内置兜底规则生效
            log.warn("sentinel 流控规则接入 Nacos 失败, dataId = {}, 将使用内置兜底规则",
                    datasource.getFlowDataId(), e);
        }
    }

    private void registerDegradeRules(Properties nacosProperties, GatewayProperties.Datasource datasource) {
        try {
            NacosDataSource<List<DegradeRule>> dataSource = new NacosDataSource<>(
                    nacosProperties, datasource.getGroupId(), datasource.getDegradeDataId(),
                    source -> objectMapper.readValue(source, new TypeReference<List<DegradeRule>>() {
                    }));
            DegradeRuleManager.register2Property(dataSource.getProperty());
            log.info("sentinel 熔断规则已注册 Nacos 数据源, dataId = {}, group = {}, Nacos 不可用时回退内置兜底规则",
                    datasource.getDegradeDataId(), datasource.getGroupId());
        } catch (Exception e) {
            log.warn("sentinel 熔断规则接入 Nacos 失败, dataId = {}, 将使用内置兜底规则",
                    datasource.getDegradeDataId(), e);
        }
    }

    private Properties buildNacosProperties(GatewayProperties.Datasource datasource) {
        Properties nacosProperties = new Properties();
        nacosProperties.put(PropertyKeyConst.SERVER_ADDR, datasource.getServerAddr());
        nacosProperties.put(PropertyKeyConst.USERNAME, datasource.getUsername());
        nacosProperties.put(PropertyKeyConst.PASSWORD, datasource.getPassword());
        if (StringUtils.hasText(datasource.getNamespace())) {
            nacosProperties.put(PropertyKeyConst.NAMESPACE, datasource.getNamespace());
        }
        return nacosProperties;
    }
}
