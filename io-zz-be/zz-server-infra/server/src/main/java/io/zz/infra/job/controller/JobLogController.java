package io.zz.infra.job.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.job.api.JobLogApi;
import io.zz.infra.job.entity.JobLog;
import io.zz.infra.job.service.JobLogBeanConverter;
import io.zz.infra.job.service.JobLogService;
import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.cloud.vo.JobLogVO.Status;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.web.context.IgnoreAuth;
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

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 任务日志接口。
 * <ul>
 *     <li>{@code /save-batch}：对外契约（{@link JobLogApi}），各服务批量上报入口；</li>
 *     <li>{@code /page /list /detail}：管理端查询。</li>
 * </ul>
 * save-batch 属于高频上报接口且请求体本身就是要记录的日志，加 {@link IgnoreApiConsoleLog}
 * 避免被 ApiLogAspect 再次记日志（套娃）。
 */
@RestController
@RequestMapping("/job-log")
@RequiredArgsConstructor
public class JobLogController implements JobLogApi {

    private final JobLogService jobLogService;
    private final JobLogBeanConverter jobLogBeanConverter;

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
        List<JobLog> logs = req.getLogs().stream().map(jobLogBeanConverter::fromApiLog)
                .peek(e -> e.setServerName(callerServername))
                .toList();
        jobLogService.saveBatch(logs);
    }

    @Override
    @PostMapping("/get-previous-context")
    @IgnoreAuth
    @IgnoreApiConsoleLog
    public JobLogClient.GetPreviousContextResp getPreviousContext(GetPreviousContextReq req) {
        Zssert.checkNonNull(req, "请求不能为空");
        String callerServername = ZzContext.getCallerServername();
        return jobLogService.getPreviousContext(callerServername, req.getHandler());
    }

    @PostMapping("/page")
    public IPage<JobLogService.JobLogDTO> page(@RequestBody JobLogService.PageReq req) {
        return jobLogService.page(req);
    }

    @PostMapping("/list")
    public List<JobLogService.JobLogDTO> list(@RequestBody JobLogService.ListReq req) {
        return jobLogService.list(req);
    }

    @PostMapping("/detail")
    public JobLogService.JobLogDTO detail(@RequestBody JobLogService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return jobLogService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody JobLogService.StatReq req) {
        return jobLogService.stat(req);
    }

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        List<WebOption> statuses = Arrays.stream(Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses);
    }
}
