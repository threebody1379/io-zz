package io.zz.report.def.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.report.def.support.DataSourceTestResult;
import io.zz.report.def.entity.DataSourceType;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.def.service.ReportDataSourceService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 报表数据源接口；服务内路径 /datasource/**，网关前缀 /report/**。
 */
@RestController
@RequestMapping("/datasource")
@RequiredArgsConstructor
public class ReportDataSourceController {

    private final ReportDataSourceService reportDataSourceService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(DataSourceType.values())
                .map(type -> WebOption.builder()
                        .code(type.name())
                        .name(type.getDesc())
                        .ext(Map.of(
                                "driverClass", StringUtils.defaultString(type.getDriverClass()),
                                "defaultPort", type.getDefaultPort(),
                                "testQuery", type.getTestQuery()))
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("types", types, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<ReportDataSourceService.ReportDataSourceDTO> page(
            @RequestBody ReportDataSourceService.PageReq req) {
        return reportDataSourceService.page(req);
    }

    @PostMapping("/list")
    public List<ReportDataSourceService.ReportDataSourceDTO> list(
            @RequestBody ReportDataSourceService.ListReq req) {
        return reportDataSourceService.list(req);
    }

    @PostMapping("/detail")
    public ReportDataSourceService.ReportDataSourceDTO detail(
            @RequestBody ReportDataSourceService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return reportDataSourceService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ReportDataSourceService.StatReq req) {
        return reportDataSourceService.stat(req);
    }

    @PostMapping("/upsert")
    public ReportDataSourceService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                                    WebOperator operator) {
        return reportDataSourceService.upsert(req.toReq(operator));
    }

    /**
     * 连接测试：只读，不落库、不发事件，不需要操作人。
     */
    @PostMapping("/test-connection")
    public DataSourceTestResult testConnection(
            @RequestBody ReportDataSourceService.TestConnectionReq req) {
        return reportDataSourceService.testConnection(req);
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        DataSourceType type;
        String host;
        Integer port;
        String databaseName;
        String schemaName;
        String jdbcUrl;
        String driverClass;
        String username;
        /** 留空表示不修改（新增时表示无密码） */
        String password;
        String testQuery;
        String params;
        String description;
        EnableEnum status;
        Integer priority;
        List<String> updateNullFields;

        public ReportDataSourceService.UpsertReq toReq(WebOperator operator) {
            return ReportDataSourceService.UpsertReq.builder()
                    .dataSource(ReportDataSource.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .host(host)
                            .port(port)
                            .databaseName(databaseName)
                            .schemaName(schemaName)
                            .jdbcUrl(jdbcUrl)
                            .driverClass(driverClass)
                            .username(username)
                            .password(password)
                            .testQuery(testQuery)
                            .params(params)
                            .description(description)
                            .status(status)
                            .priority(priority)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("维护报表数据源")
                    .operator(operator)
                    .build();
        }
    }
}
