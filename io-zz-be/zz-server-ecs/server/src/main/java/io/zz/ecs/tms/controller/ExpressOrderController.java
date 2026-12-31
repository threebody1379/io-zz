package io.zz.ecs.tms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.ecs.tms.service.ExpressOrderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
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

/**
 * 物流单管理端接口（供应商档案见 {@code /tms/supplier}）。
 */
@RestController
@RequestMapping("/tms/express-order")
@RequiredArgsConstructor
public class ExpressOrderController {
    private final ExpressOrderService expressOrderService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(ExpressOrder.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<ExpressOrderService.ExpressOrderDTO> page(@RequestBody ExpressOrderService.PageReq req) {
        return expressOrderService.page(req);
    }

    @PostMapping("/list")
    public List<ExpressOrderService.ExpressOrderDTO> list(@RequestBody ExpressOrderService.ListReq req) {
        return expressOrderService.list(req);
    }

    @PostMapping("/detail")
    public ExpressOrderService.ExpressOrderDTO detail(@RequestBody ExpressOrderService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedSupplier(true);
        return expressOrderService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /**
     * 向承运商查询运单当前状态：只读，不回写本地 status；未接入适配器的供应商会被拒绝。
     */
    @PostMapping("/status")
    public ExpressOrderService.StatusDTO status(@RequestBody ExpressOrderService.StatusReq req) {
        return expressOrderService.queryStatus(req);
    }

    /**
     * 发货下单取号：正常由 {@code ExpressOrderHandler} 消费物流单变更事件自动触发，
     * 此端点仅用于失败补偿 / 手工补发；已有运单号的单据会拒绝重复下单。
     */
    @PostMapping("/dispatch")
    public ExpressOrderService.UpsertDTO dispatch(@RequestBody ExpressOrderService.DispatchReq req,
                                                  WebOperator operator) {
        req.setOperator(operator);
        return expressOrderService.dispatch(req);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ExpressOrderService.StatReq req) {
        return expressOrderService.stat(req);
    }

    @PostMapping("/upsert")
    public ExpressOrderService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                            WebOperator operator) {
        return expressOrderService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：物流单号由后端生成，不接收；关联供应商只传 supplierId。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long supplierId;
        String trackingNo;
        Long orderId;
        String orderNo;
        ExpressOrder.Status status;
        String senderName;
        String senderPhone;
        String senderAddress;
        String receiverName;
        String receiverPhone;
        String receiverAddress;
        Integer quantity;
        BigDecimal weight;
        BigDecimal freightAmount;
        LocalDateTime shipTime;
        LocalDateTime deliveryTime;
        String remark;
        /**
         * 需要显式置空的字段（Java 属性名，如 {@code deliveryTime}）；不传表示不修改。
         */
        List<String> updateNullFields;

        public ExpressOrderService.UpsertReq toReq(WebOperator operator) {
            return ExpressOrderService.UpsertReq.builder()
                    .expressOrder(ExpressOrder.builder()
                            .id(id)
                            .supplierId(supplierId)
                            .trackingNo(trackingNo)
                            .orderId(orderId)
                            .orderNo(orderNo)
                            .status(status)
                            .senderName(senderName)
                            .senderPhone(senderPhone)
                            .senderAddress(senderAddress)
                            .receiverName(receiverName)
                            .receiverPhone(receiverPhone)
                            .receiverAddress(receiverAddress)
                            .quantity(quantity)
                            .weight(weight)
                            .freightAmount(freightAmount)
                            .shipTime(shipTime)
                            .deliveryTime(deliveryTime)
                            .remark(remark)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新物流单")
                    .operator(operator)
                    .build();
        }
    }
}
