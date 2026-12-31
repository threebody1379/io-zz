package io.zz.infra.foundation.controller;

import io.zz.support.cloud.server.ServerCenter;
import io.zz.support.common.web.WebOption;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 基础设施公共入口：注册中心后端服务列表等跨业务模块复用的基础数据。
 */
@RestController
@RequestMapping("/be/server")
@RequiredArgsConstructor
public class FoundationController {

    private final ObjectProvider<ServerCenter> serverCenterProvider;

    /**
     * 注册中心后端服务名列表，供 config、seqno 等模块的「归属服务」下拉使用。
     */
    @PostMapping("/list")
    public List<WebOption> ownerList() {
        ServerCenter serverCenter = serverCenterProvider.getIfAvailable();
        if (serverCenter == null) {
            return List.of();
        }
        return serverCenter.listAll().stream()
                .map(server -> WebOption.builder()
                        .code(server.getServername())
                        .name(server.getServername())
                        .build())
                .toList();
    }
}
