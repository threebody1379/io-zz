package io.zz.support.cloud.server;

import java.util.List;

/**
 * 服务信息中心：用于在本服务内获取其它服务的实例信息或访问地址。
 * <p>
 * 目前提供两种实现（通过 {@code io.zz.support.cloud.mode} 切换）：
 * <ul>
 *     <li>{@code nacos}：从 Nacos 注册中心实时查询（默认）</li>
 *     <li>{@code local}：读取本地静态配置</li>
 * </ul>
 */
public interface ServerCenter {

    /**
     * 按服务名获取服务信息（含实例列表）。
     *
     * @param servername 服务名
     * @return 服务信息，服务不存在或无可用实例时返回 null
     */
    Server getServer(String servername);

    /**
     * 按服务名获取该服务一个可用实例的访问地址（http://ip:port 或显式 url）。
     *
     * @param servername 服务名
     * @return 完整访问地址
     * @throws io.zz.support.common.exception.BusinessException 服务不存在或无可用实例时抛出
     */
    String getServerUrl(String servername);

    /**
     * 返回所有已知服务（含实例列表）。
     *
     * @return 服务列表，无任何服务时返回空列表（不返回 null）
     */
    List<Server> listAll();
}
