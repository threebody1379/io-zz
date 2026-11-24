package io.zz.wms.outbound.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.wms.outbound.domain.CheckTask.CheckTaskStatus;
import io.zz.wms.outbound.domain.OutboundItem;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundType;
import io.zz.wms.outbound.domain.PickTask.PickStatus;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 出库单接口；服务内路径 /outbound/**，网关前缀 /wms/**。动作端点与 core 一样只做分发。 */
@RestController
@RequestMapping("/outbound")
@RequiredArgsConstructor
public class OutboundController {
    private final OutboundService outboundService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "types", Arrays.stream(OutboundType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(OutboundStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "receiverTypes", List.of(
                        WebOption.builder().code("CUSTOMER").name("客户").build(),
                        WebOption.builder().code("DEPARTMENT").name("部门").build(),
                        WebOption.builder().code("WAREHOUSE").name("仓库").build()),
                "pickStatuses", Arrays.stream(PickStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "checkStatuses", Arrays.stream(CheckTaskStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<OutboundService.OutboundOrderDTO> page(@RequestBody OutboundService.PageReq req) {
        return outboundService.page(req);
    }

    @PostMapping("/list")
    public List<OutboundService.OutboundOrderDTO> list(@RequestBody OutboundService.ListReq req) {
        return outboundService.list(req);
    }

    @PostMapping("/detail")
    public OutboundService.OutboundOrderDTO detail(@RequestBody OutboundService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedItems(true);
        req.setNeedPickTasks(true);
        req.setNeedCheckTasks(true);
        req.setNeedRecords(true);
        return outboundService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OutboundService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return outboundService.upsert(req.toReq(operator));
    }

    @PostMapping("/allocate")
    public OutboundProcessor.ActionDTO allocate(@RequestBody @Validated OrderActionReq req, WebOperator operator) {
        return process(OutboundProcessor.Action.ALLOCATE, req, req.getOrderId(), operator);
    }

    @PostMapping("/pick")
    public OutboundProcessor.ActionDTO pick(@RequestBody @Validated PickReq req, WebOperator operator) {
        return process(OutboundProcessor.Action.PICK, req, req.getOrderId(), operator);
    }

    @PostMapping("/check")
    public OutboundProcessor.ActionDTO check(@RequestBody @Validated CheckReq req, WebOperator operator) {
        return process(OutboundProcessor.Action.CHECK, req, req.getOrderId(), operator);
    }

    @PostMapping("/ship")
    public OutboundProcessor.ActionDTO ship(@RequestBody @Validated OrderActionReq req, WebOperator operator) {
        return process(OutboundProcessor.Action.SHIP, req, req.getOrderId(), operator);
    }

    @PostMapping("/complete")
    public OutboundProcessor.ActionDTO complete(@RequestBody @Validated OrderActionReq req, WebOperator operator) {
        return process(OutboundProcessor.Action.COMPLETE, req, req.getOrderId(), operator);
    }

    @PostMapping("/cancel")
    public OutboundProcessor.ActionDTO cancel(@RequestBody @Validated OrderActionReq req, WebOperator operator) {
        return process(OutboundProcessor.Action.CANCEL, req, req.getOrderId(), operator);
    }

    /** 请求体原样进 params，动作私有字段由各 processor 的 Param 解析。 */
    private OutboundProcessor.ActionDTO process(OutboundProcessor.Action action, Object body,
                                                Long orderId, WebOperator operator) {
        return outboundService.process(OutboundService.ProcessReq.builder()
                        .action(action)
                        .orderId(orderId)
                        .params(JsonUtil.convert(body, Map.class))
                        .operator(operator)
                        .build())
                .data(OutboundProcessor.ActionDTO.class);
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        OutboundType outboundType;
        OutboundStatus status;
        Long warehouseId;
        String sourceOrderNo;
        String receiverType;
        Long receiverId;
        String receiverName;
        Long waveId;
        String consignee;
        String consigneePhone;
        String deliveryAddress;
        LocalDateTime planDate;
        String remark;
        Integer version;
        List<OutboundItem> items;
        Set<Long> removedItemIds;
        List<String> updateNullFields;

        public OutboundService.UpsertReq toReq(WebOperator operator) {
            return OutboundService.UpsertReq.builder()
                    .order(io.zz.wms.outbound.domain.OutboundOrder.builder()
                            .id(id).code(code).outboundType(outboundType).status(status)
                            .warehouseId(warehouseId).sourceOrderNo(sourceOrderNo)
                            .receiverType(receiverType).receiverId(receiverId).receiverName(receiverName)
                            .waveId(waveId).consignee(consignee).consigneePhone(consigneePhone)
                            .deliveryAddress(deliveryAddress).planDate(planDate).remark(remark).version(version)
                            .build())
                    .items(items)
                    .removedItemIds(removedItemIds)
                    .updateNullFields(updateNullFields)
                    .scene("编辑出库单")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class OrderActionReq {
        Long orderId;
        Integer version;
    }

    @Data
    static class PickReq {
        Long orderId;
        Long taskId;
        BigDecimal qty;
        Integer taskVersion;
        String remark;
    }

    @Data
    static class CheckReq {
        Long orderId;
        Long taskId;
        BigDecimal qty;
        Integer taskVersion;
        Boolean passed;
        String remark;
    }
}
