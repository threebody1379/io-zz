package io.zz.wms.quality.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.json.JsonUtil;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.QualityResult;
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
                "results", Arrays.stream(QualityResult.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "sources", Arrays.stream(QualityTask.SourceType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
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
        return qualityTaskService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public QualityTaskService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return qualityTaskService.upsert(req.toReq(operator));
    }

    @PostMapping("/judge")
    public QualityProcessor.ActionDTO judge(@RequestBody @Validated JudgeReq req, WebOperator operator) {
        return qualityTaskService.process(QualityTaskService.ProcessReq.builder()
                        .action(QualityProcessor.Action.JUDGE)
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

    @Data
    static class JudgeReq {
        Long taskId;
        Integer version;
        /** true = 合格；false = 不合格（已有不合格记录时表示复检合格） */
        Boolean passed;
        Integer lpnVersion;
        Integer freezeVersion;
        String remark;
    }
}
