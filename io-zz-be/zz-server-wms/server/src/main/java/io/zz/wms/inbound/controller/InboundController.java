package io.zz.wms.inbound.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.inbound.domain.InboundItem;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.domain.InboundOrder.InboundType;
import io.zz.wms.inbound.domain.InboundOrder.PartnerType;
import io.zz.wms.inbound.domain.InboundOrder.SourceOrderType;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.InboundService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 入库单接口；服务内路径 /inbound/**，网关前缀 /wms/**。动作端点与 core 一样只做分发。 */
@RestController
@RequestMapping("/inbound")
@RequiredArgsConstructor
public class InboundController {
    private final InboundService inboundService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "types", Arrays.stream(InboundType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(InboundStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "sourceOrderTypes", Arrays.stream(SourceOrderType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "partnerTypes", Arrays.stream(PartnerType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<InboundService.InboundOrderDTO> page(@RequestBody InboundService.PageReq req) {
        return inboundService.page(req);
    }

    @PostMapping("/list")
    public List<InboundService.InboundOrderDTO> list(@RequestBody InboundService.ListReq req) {
        return inboundService.list(req);
    }

    @PostMapping("/detail")
    public InboundService.InboundOrderDTO detail(@RequestBody InboundService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedItems(true);
        req.setNeedRecords(true);
        return inboundService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public InboundService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return inboundService.upsert(req.toReq(operator));
    }

    @PostMapping("/arrive")
    public InboundProcessor.ActionDTO arrive(@RequestBody @Validated OrderActionReq req, WebOperator operator) {
        return process(InboundProcessor.Action.ARRIVE, req, req.getOrderId(), operator);
    }

    @PostMapping("/receive")
    public InboundProcessor.ActionDTO receive(@RequestBody @Validated ReceiveReq req, WebOperator operator) {
        return process(InboundProcessor.Action.RECEIVE, req, req.getOrderId(), operator);
    }

    @PostMapping("/putaway")
    public InboundProcessor.ActionDTO putaway(@RequestBody @Validated PutawayReq req, WebOperator operator) {
        return process(InboundProcessor.Action.PUTAWAY, req, req.getOrderId(), operator);
    }

    @PostMapping("/complete")
    public InboundProcessor.ActionDTO complete(@RequestBody @Validated OrderActionReq req, WebOperator operator) {
        return process(InboundProcessor.Action.COMPLETE, req, req.getOrderId(), operator);
    }

    @PostMapping("/cancel")
    public InboundProcessor.ActionDTO cancel(@RequestBody @Validated OrderActionReq req, WebOperator operator) {
        return process(InboundProcessor.Action.CANCEL, req, req.getOrderId(), operator);
    }

    /** 请求体原样进 params，动作私有字段由各 processor 的 Param 解析。 */
    private InboundProcessor.ActionDTO process(InboundProcessor.Action action, Object body,
                                               Long orderId, WebOperator operator) {
        return inboundService.process(InboundService.ProcessReq.builder()
                        .action(action)
                        .orderId(orderId)
                        .params(JsonUtil.convert(body, Map.class))
                        .operator(operator)
                        .build())
                .data(InboundProcessor.ActionDTO.class);
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        InboundType inboundType;
        InboundStatus status;
        Long warehouseId;
        SourceOrderType sourceOrderType;
        String sourceOrderNo;
        PartnerType partnerType;
        Long partnerId;
        String partnerName;
        LocalDateTime planDate;
        String remark;
        Integer version;
        List<InboundItem> items;
        Set<Long> removedItemIds;
        List<String> updateNullFields;

        public InboundService.UpsertReq toReq(WebOperator operator) {
            return InboundService.UpsertReq.builder()
                    .order(io.zz.wms.inbound.domain.InboundOrder.builder()
                            .id(id).code(code).inboundType(inboundType).status(status)
                            .warehouseId(warehouseId).sourceOrderType(sourceOrderType).sourceOrderNo(sourceOrderNo)
                            .partnerType(partnerType).partnerId(partnerId).partnerName(partnerName)
                            .planDate(planDate).remark(remark).version(version)
                            .build())
                    .items(items)
                    .removedItemIds(removedItemIds)
                    .updateNullFields(updateNullFields)
                    .scene("编辑入库单")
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
    static class ReceiveReq {
        Long orderId;
        Long itemId;
        BigDecimal qty;
        String lpnCode;
        Lpn.LpnType lpnType;
        Long locationId;
        String batchNo;
        LocalDate productionDate;
        LocalDate expiryDate;
        BigDecimal unitWeight;
        BigDecimal unitVolume;
        String remark;
    }

    @Data
    static class PutawayReq {
        Long orderId;
        Long lpnId;
        Integer lpnVersion;
        Long targetLocationId;
        String remark;
    }
}
