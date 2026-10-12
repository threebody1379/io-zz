package io.zz.infra.oplog.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.oplog.api.OplogApi;
import io.zz.infra.oplog.entity.Oplog;
import io.zz.infra.oplog.service.OplogBeanConverter;
import io.zz.infra.oplog.service.OplogService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.web.log.ApiOplog;
import io.zz.support.web.log.IgnoreApiConsoleLog;
import io.zz.support.web.log.IgnoreType;
import lombok.RequiredArgsConstructor;
import org.springframework.util.CollectionUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 操作日志接口。
 * <ul>
 *     <li>{@code /save-batch}：对外契约（{@link OplogApi}），各服务批量上报入口；</li>
 *     <li>{@code /page /list /detail}：管理端查询。</li>
 * </ul>
 * save-batch 属于高频上报接口且请求体本身就是要记录的日志，加 {@link IgnoreApiConsoleLog}
 * 避免被 ApiLogAspect 再次记日志（套娃）。
 */
@RestController
@RequestMapping("/oplog")
@RequiredArgsConstructor
public class OplogController implements OplogApi {

    private final OplogService oplogService;
    private final OplogBeanConverter oplogBeanConverter;

    @Override
    @PostMapping("/save-batch")
    @IgnoreAuth
    @IgnoreApiConsoleLog
    @ApiOplog(ignoreTypes = IgnoreType.BOTH)
    public void sendBatch(@RequestBody @Validated SendBatchReq req) {
        if (req == null || CollectionUtils.isEmpty(req.getLogs())) {
            return;
        }
        String callerServername = ZzContext.getCallerServername();
        List<Oplog> logs = req.getLogs().stream().map(oplogBeanConverter::fromApiLog)
                .peek(e -> e.setServerName(callerServername))
                .toList();
        oplogService.saveBatch(logs);
    }

    @PostMapping("/page")
    public IPage<OplogService.OplogDTO> page(@RequestBody OplogService.PageReq req) {
        return oplogService.page(req);
    }

    @PostMapping("/list")
    public List<OplogService.OplogDTO> list(@RequestBody OplogService.ListReq req) {
        return oplogService.list(req);
    }

    @PostMapping("/detail")
    public OplogService.OplogDTO detail(@RequestBody OplogService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return oplogService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody OplogService.StatReq req) {
        return oplogService.stat(req);
    }
}
