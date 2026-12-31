package io.zz.wms.transfer.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.wms.transfer.domain.TransferItem;
import io.zz.wms.transfer.domain.TransferOrder;
import io.zz.wms.transfer.domain.TransferOrder.TransferStatus;
import io.zz.wms.transfer.domain.TransferOrder.TransferType;
import io.zz.wms.transfer.processor.TransferProcessor;
import io.zz.wms.transfer.service.TransferService;
import lombok.Data;
import lombok.EqualsAndHashCode;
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

/** 调拨单接口；服务内路径 /transfer/**，网关前缀 /wms/**。动作端点只做分发。 */
@RestController
@RequestMapping("/transfer")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "types", Arrays.stream(TransferType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(TransferStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<TransferService.TransferOrderDTO> page(@RequestBody TransferService.PageReq req) {
        return transferService.page(req);
    }

    @PostMapping("/list")
    public List<TransferService.TransferOrderDTO> list(@RequestBody TransferService.ListReq req) {
        return transferService.list(req);
    }

    @PostMapping("/detail")
    public TransferService.TransferOrderDTO detail(@RequestBody TransferService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedItems(true);
        req.setNeedRecords(true);
        return transferService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public TransferService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return transferService.upsert(req.toReq(operator));
    }

    @PostMapping("/ship")
    public TransferProcessor.ActionDTO ship(@RequestBody @Validated ShipReq req, WebOperator operator) {
        return process(TransferProcessor.Action.SHIP, req, operator);
    }

    @PostMapping("/transit")
    public TransferProcessor.ActionDTO transit(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(TransferProcessor.Action.TRANSIT, req, operator);
    }

    @PostMapping("/receive")
    public TransferProcessor.ActionDTO receive(@RequestBody @Validated ReceiveReq req, WebOperator operator) {
        return process(TransferProcessor.Action.RECEIVE, req, operator);
    }

    @PostMapping("/complete")
    public TransferProcessor.ActionDTO complete(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(TransferProcessor.Action.COMPLETE, req, operator);
    }

    @PostMapping("/cancel")
    public TransferProcessor.ActionDTO cancel(@RequestBody @Validated ActionReq req, WebOperator operator) {
        return process(TransferProcessor.Action.CANCEL, req, operator);
    }

    private TransferProcessor.ActionDTO process(TransferProcessor.Action action,
                                                Object req, WebOperator operator) {
        Long orderId = req instanceof ActionReq actionReq ? actionReq.getOrderId() : null;
        return transferService.process(TransferService.ProcessReq.builder()
                        .action(action)
                        .orderId(orderId)
                        .params(JsonUtil.convert(req, Map.class))
                        .operator(operator)
                        .build())
                .data(TransferProcessor.ActionDTO.class);
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        TransferType transferType;
        TransferStatus status;
        Long fromWarehouseId;
        Long toWarehouseId;
        String sourceOrderNo;
        LocalDateTime planDate;
        String remark;
        Integer version;
        List<TransferItem> items;
        Set<Long> removedItemIds;
        List<String> updateNullFields;

        public TransferService.UpsertReq toReq(WebOperator operator) {
            return TransferService.UpsertReq.builder()
                    .order(TransferOrder.builder()
                            .id(id).code(code).transferType(transferType).status(status)
                            .fromWarehouseId(fromWarehouseId).toWarehouseId(toWarehouseId)
                            .sourceOrderNo(sourceOrderNo).planDate(planDate).remark(remark).version(version)
                            .build())
                    .items(items)
                    .removedItemIds(removedItemIds)
                    .updateNullFields(updateNullFields)
                    .scene(id == null ? "创建调拨单" : "更新调拨单")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ActionReq {
        Long orderId;
        Integer version;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    static class ShipReq extends ActionReq {
        List<ShipItemReq> items;
    }

    @Data
    static class ShipItemReq {
        Long itemId;
        List<ShipLineReq> lines;
    }

    @Data
    static class ShipLineReq {
        Long lpnId;
        Integer lpnVersion;
        BigDecimal qty;
        String remark;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    static class ReceiveReq extends ActionReq {
        List<ReceiveItemReq> items;
    }

    @Data
    static class ReceiveItemReq {
        Long itemId;
        List<ReceiveLineReq> lines;
    }

    @Data
    static class ReceiveLineReq {
        Long lpnId;
        Long targetLocationId;
        String remark;
    }
}
