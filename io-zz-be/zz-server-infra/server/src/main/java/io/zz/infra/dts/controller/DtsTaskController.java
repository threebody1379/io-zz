package io.zz.infra.dts.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.dts.entity.DtsTask;
import io.zz.infra.dts.service.DtsTaskService;
import io.zz.support.common.cloud.DtsTaskClient;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.web.context.ZzContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 上传下载中心任务接口。
 * <ul>
 *     <li>{@code /page /list /detail /stat}：管理端查询。</li>
 * </ul>
 */
@RestController
@RequestMapping("/dts-task")
@RequiredArgsConstructor
public class DtsTaskController {
    private final DtsTaskService dtsTaskService;

    @PostMapping("/upsert")
    public Long upsert(@RequestBody DtsTaskClient.DtsTaskConsumer.UpsertReq req, WebOperator operator) {
        String servername = ZzContext.getCallerServername();
        DtsTask dtsTask = DtsTask.builder()
                .id(req.getId())
                .servername(servername)
                .scene(req.getScene())
                .type(req.getType() == null ? null : DtsTask.Type.valueOf(req.getType().name()))
                .status(req.getStatus() == null ? null : DtsTask.Status.valueOf(req.getStatus().name()))
                .filename(req.getFilename())
                .url(req.getUrl())
                .failMsg(req.getFailMsg())
                .rowCount(req.getRowCount())
                .endTime(req.getEndTime())
                .build();

        DtsTaskService.UpsertDTO dto = dtsTaskService.upsert(
                DtsTaskService.UpsertReq.builder().dtsTask(dtsTask)
                        .operator(operator).build());
        return dto.getDtsTask().getId();
    }

    @PostMapping("/page")
    public IPage<DtsTaskService.DtsTaskDTO> page(@RequestBody DtsTaskService.PageReq req) {
        return dtsTaskService.page(req);
    }

    @PostMapping("/list")
    public List<DtsTaskService.DtsTaskDTO> list(@RequestBody DtsTaskService.ListReq req) {
        return dtsTaskService.list(req);
    }

    @PostMapping("/detail")
    public DtsTaskService.DtsTaskDTO detail(@RequestBody DtsTaskService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return dtsTaskService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody DtsTaskService.StatReq req) {
        return dtsTaskService.stat(req);
    }

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        List<WebOption> types = Arrays.stream(DtsTask.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(DtsTask.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("types", types, "statuses", statuses);
    }
}
