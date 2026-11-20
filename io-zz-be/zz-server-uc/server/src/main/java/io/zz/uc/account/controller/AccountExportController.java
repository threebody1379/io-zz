package io.zz.uc.account.controller;

import com.alibaba.excel.support.ExcelTypeEnum;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.excel.exportor.ExportSheetMeta;
import io.zz.support.excel.exportor.ExportSheetMeta.Header;
import io.zz.support.excel.exportor.Exporter;
import io.zz.support.excel.exportor.ExporterBuilder;
import io.zz.support.excel.exportor.ExporterBuilder.ExportMeta;
import io.zz.uc.account.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 账户导出 Controller：走异步导出通道（DTS 任务 + OSS），不阻塞请求线程。
 */
@RestController
@RequiredArgsConstructor
public class AccountExportController {

    private final ExporterBuilder exporterBuilder;
    private final AccountService accountService;

    private static final int EXPORT_LIMIT = 10000;
    private static final List<Header> HEADER = List.of(
            Header.of("用户名", "/accountName"),
            Header.of("昵称", "/nickName"),
            Header.of("邮箱", "/email"),
            Header.of("手机号", "/phone"),
            Header.of("部门", "/org/name"),
            Header.of("状态", "/status"),
            Header.builder().name("创建时间").jsonPointer("/createTime")
                    .valueType(ExportSheetMeta.ValueType.DATE_TIME).build());

    /**
     * 异步导出账户 Excel：筛选条件与 {@code /account/list} 完全一致，最多导出 {@value #EXPORT_LIMIT} 条。
     * 立即返回 DTS 任务 id，前端凭此轮询任务状态并获取最终下载地址。
     */
    @PostMapping("/account/export/async")
    public Map<String, Long> export(@RequestBody AccountService.PageReq req) {
        req.setNeedOrg(true);
        req.setPageSize(100);

        Exporter exporter = exporterBuilder.build(ExportMeta.builder()
                .scene("用户导出")
                .filename("用户列表.xlsx")
                .type(ExcelTypeEnum.XLSX)
                .appendTimeToFilename(true)
                .metas(List.of(ExportSheetMeta.builder()
                        .sheetName("用户")
                        .headers(HEADER)
                        .pageValueSupplier(integer -> {
                            req.setPage(integer);
                            IPage<AccountService.AccountDTO> page = accountService.page(req);
                            return PageConverter.toResp(page);
                        })
                        .limit(EXPORT_LIMIT)
                        .build()))
                .build());

        Long taskId = exporter.exportAsync();
        return Map.of("taskId", taskId);
    }
}
