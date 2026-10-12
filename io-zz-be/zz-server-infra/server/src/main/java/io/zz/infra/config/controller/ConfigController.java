package io.zz.infra.config.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.config.entity.Config;
import io.zz.infra.config.service.ConfigService;
import io.zz.support.cloud.server.ServerCenter;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.cloud.vo.ConfigDict;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.web.log.ApiOplog;
import io.zz.support.web.log.IgnoreApiConsoleLog;
import io.zz.support.web.log.IgnoreType;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/config")
@RequiredArgsConstructor
public class ConfigController {
    private final ConfigService configService;
    private final ObjectProvider<ServerCenter> serverCenterProvider;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(Config.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("status", status, "types", types);
    }

    @PostMapping("/page")
    public IPage<ConfigService.ConfigDTO> page(@RequestBody ConfigService.PageReq req) {
        return configService.page(req);
    }

    @PostMapping("/list")
    public List<ConfigService.ConfigDTO> list(@RequestBody ConfigService.ListReq req) {
        return configService.list(req);
    }

    @PostMapping("/owner/list")
    public List<WebOption> ownerList() {
        // config 仅面向后端服务，下拉直接列出所有后端服务名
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

    @PostMapping("/detail")
    public ConfigService.ConfigDTO detail(@RequestBody ConfigService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return configService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ConfigService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return configService.upsert(req.toReq(operator));
    }

    @IgnoreAuth
    @IgnoreApiConsoleLog
    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    @PostMapping("/get-if-changed")
    public ConfigDict getIfChanged(@RequestBody GetIfChangedReq req) {
        String servername = ZzContext.getCallerServername();
        return configService.getIfChanged(Optional.ofNullable(req.getServerName()).orElse(servername), req.getWatermark());
    }

    @Data
    static class GetIfChangedReq {
        Long watermark;
        String serverName;
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String servername;
        Config.Type type;
        EnableEnum status;
        String remark;

        public ConfigService.UpsertReq toReq(WebOperator operator) {
            return ConfigService.UpsertReq.builder()
                    .config(Config.builder()
                            .id(id)
                            .servername(servername)
                            .type(type)
                            .status(status)
                            .remark(remark)
                            .build())
                    .scene("更新服务配置")
                    .operator(operator)
                    .build();
        }
    }
}
