package io.zz.support.cloud.server.impl;

import io.zz.support.cloud.server.ServerCenter;
import io.zz.support.cloud.server.Server;
import io.zz.support.common.exception.ResultCode;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@link ServerCenter} 的抽象骨架。
 * <p>
 * 子类只需实现 {@link #getServer(String)} 负责"按服务名查出实例列表"（本地配置或注册中心），
 * 实例选择与访问地址拼接策略统一由本类提供。
 */
public abstract class AbstractServerCenter implements ServerCenter {

    private static final String DEFAULT_SCHEMA = "http";

    /**
     * 各服务独立的轮询游标（key = servername），{@link #getServerUrl(String)} 在实例间轮询取地址。
     * <p>
     * 计数器必须按服务隔离：若全局共用一个，不同服务（实例数各异）的请求交错推进同一个计数器，
     * 对某一服务而言相邻请求间的计数增量不再连续为 1，会出现实例漏选、长期固定命中同一实例。
     */
    private final ConcurrentHashMap<String, AtomicInteger> roundRobinIndexes = new ConcurrentHashMap<>();

    @Override
    public String getServerUrl(String servername) {
        Server server = getServer(servername);
        if (server == null) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("未发现服务: " + servername);
        }
        List<Server.Instance> instances = server.getInstances();
        if (instances == null || instances.isEmpty()) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("服务无可用实例: " + servername);
        }
        // 按服务取各自的轮询游标后取模，保证同一服务连续调用在实例间均匀轮询（并发安全）；
        // 实例列表动态变化（注册中心上下线）时取模短暂不均属轮询本质，可接受
        AtomicInteger counter = roundRobinIndexes.computeIfAbsent(servername, k -> new AtomicInteger());
        Server.Instance instance = instances.get(Math.floorMod(counter.getAndIncrement(), instances.size()));
        String url = resolveUrl(instance);
        if (StringUtils.isBlank(url)) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("服务实例缺少访问地址: " + servername);
        }
        return url;
    }

    /**
     * 组装单个实例的访问地址：优先使用显式配置的 url，否则按 schema://ip:port 拼接。
     *
     * @param instance 实例信息
     * @return 完整访问地址，实例为空或缺地址信息时返回 null
     */
    protected String resolveUrl(Server.Instance instance) {
        if (instance == null) {
            return null;
        }
        if (StringUtils.isNotBlank(instance.getUrl())) {
            return instance.getUrl();
        }
        if (StringUtils.isNotBlank(instance.getIp()) && instance.getPort() != null) {
            String schema = StringUtils.defaultIfBlank(instance.getSchema(), DEFAULT_SCHEMA);
            return schema + "://" + instance.getIp() + ":" + instance.getPort();
        }
        return null;
    }
}
