package io.zz.wms.quality.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.json.JsonUtil;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityInspection;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.CloseType;
import io.zz.wms.quality.domain.QualityTask.QualityResult;
import io.zz.wms.quality.domain.QualityTask.TaskStatus;
import io.zz.wms.quality.processor.QualityProcessor;
import io.zz.wms.quality.service.QualityTaskService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 质检任务接口；服务内路径 /quality/**，网关前缀 /wms/**。判定动作只做分发。 */
@RestController
@RequestMapping("/quality")
@RequiredArgsConstructor
public class QualityTaskController {
    private final QualityTaskService qualityTaskService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "results", options(Arrays.stream(QualityResult.values()).map(QualityResult::name).toList(),
                        Arrays.stream(QualityResult.values()).map(QualityResult::getDesc).toList()),
                "sources", options(Arrays.stream(QualityTask.SourceType.values()).map(QualityTask.SourceType::name).toList(),
                        Arrays.stream(QualityTask.SourceType.values()).map(QualityTask.SourceType::getDesc).toList()),
                "statuses", options(Arrays.stream(TaskStatus.values()).map(TaskStatus::name).toList(),
                        Arrays.stream(TaskStatus.values()).map(TaskStatus::getDesc).toList()),
                "closeTypes", options(Arrays.stream(CloseType.values()).map(CloseType::name).toList(),
                        Arrays.stream(CloseType.values()).map(CloseType::getDesc).toList()),
                "inspectionResults", options(Arrays.stream(QualityInspection.Result.values())
                        .map(QualityInspection.Result::name).toList(),
                        Arrays.stream(QualityInspection.Result.values()).map(QualityInspection.Result::getDesc).toList()),
                "inspectionTypes", options(Arrays.stream(QualityInspection.InspectionType.values())
                        .map(QualityInspection.InspectionType::name).toList(),
                        Arrays.stream(QualityInspection.InspectionType.values())
                                .map(QualityInspection.InspectionType::getDesc).toList()),
                "dispositionTypes", options(Arrays.stream(QualityDisposition.DispositionType.values())
                        .map(QualityDisposition.DispositionType::name).toList(),
                        Arrays.stream(QualityDisposition.DispositionType.values())
                                .map(QualityDisposition.DispositionType::getDesc).toList()),
                "dispositionStatuses", options(Arrays.stream(QualityDisposition.DispositionStatus.values())
                        .map(QualityDisposition.DispositionStatus::name).toList(),
                        Arrays.stream(QualityDisposition.DispositionStatus.values())
                                .map(QualityDisposition.DispositionStatus::getDesc).toList()));
    }

    private List<WebOption> options(List<String> codes, List<String> names) {
        return java.util.stream.IntStream.range(0, codes.size())
                .mapToObj(i -> WebOption.builder().code(codes.get(i)).name(names.get(i)).build())
                .toList();
    }

    @PostMapping("/page")
    public IPage<QualityTaskService.QualityTaskDTO> page(@RequestBody QualityTaskService.PageReq req) {
        return qualityTaskService.page(req);
    }

    @PostMapping("/list")
    public List<QualityTaskService.QualityTaskDTO> list(@RequestBody QualityTaskService.ListReq req) {
        return qualityTaskService.list(req);
    }

    @PostMapping("/detail")
    public QualityTaskService.QualityTaskDTO detail(@RequestBody QualityTaskService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedFreeze(true);
        req.setNeedRecords(true);
        req.setNeedInspections(true);
        req.setNeedDispositions(true);
        return qualityTaskService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public QualityTaskService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return qualityTaskService.upsert(req.toReq(operator));
    }

    @PostMapping("/judge")
    public QualityProcessor.ActionDTO judge(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(QualityProcessor.Action.JUDGE, req, operator);
    }

    @PostMapping("/recheck")
    public QualityProcessor.ActionDTO recheck(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(QualityProcessor.Action.RECHECK, req, operator);
    }

    @PostMapping("/dispose")
    public QualityProcessor.ActionDTO dispose(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(QualityProcessor.Action.DISPOSE, req, operator);
    }

    @PostMapping("/execute")
    public QualityProcessor.ActionDTO execute(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(QualityProcessor.Action.EXECUTE, req, operator);
    }

    private QualityProcessor.ActionDTO process(QualityProcessor.Action action, ActionReq req, WebOperator operator) {
        return qualityTaskService.process(QualityTaskService.ProcessReq.builder()
                        .action(action)
                        .taskId(req.getTaskId())
                        .params(JsonUtil.convert(req, Map.class))
                        .operator(operator)
                        .build())
                .data(QualityProcessor.ActionDTO.class);
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        QualityTask.SourceType sourceType;
        Long sourceId;
        String sourceNo;
        Long warehouseId;
        Long lpnId;
        Long skuId;
        String skuCode;
        String skuName;
        BigDecimal checkQty;
        String remark;
        Integer version;
        List<String> updateNullFields;

        public QualityTaskService.UpsertReq toReq(WebOperator operator) {
            return QualityTaskService.UpsertReq.builder()
                    .task(QualityTask.builder()
                            .id(id).code(code).sourceType(sourceType).sourceId(sourceId).sourceNo(sourceNo)
                            .warehouseId(warehouseId).lpnId(lpnId)
                            .skuId(skuId).skuCode(skuCode).skuName(skuName)
                            .checkQty(checkQty).remark(remark).version(version)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene(id == null ? "创建质检任务" : "更新质检任务")
                    .operator(operator)
                    .build();
        }
    }

    /** 质检动作通用请求：具体字段由各处理器 Param 声明，未声明字段自动忽略。 */
    @Data
    static class ActionReq {
        Long taskId;
        Integer version;
        String result;
        BigDecimal passQty;
        BigDecimal failQty;
        BigDecimal sampleQty;
        Integer lpnVersion;
        Integer freezeVersion;
        Long dispositionId;
        Integer dispositionVersion;
        String type;
        BigDecimal qty;
        String approvalResult;
        String approveRemark;
        String relatedOrderNo;
        String reason;
        String basis;
        String defectDesc;
        String remark;
    }
}
