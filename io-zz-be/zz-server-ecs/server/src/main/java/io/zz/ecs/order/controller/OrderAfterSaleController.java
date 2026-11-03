package io.zz.ecs.order.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.service.OrderAfterSaleService;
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

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 售后中心接口：查询 / 维护走标准 page / list / detail / upsert / stat。
 * <p>
 * 售后单承载取消订单 / 仅退款 / 退货退款 / 换货四类逆向交易；
 * 状态流转（审核 / 寄回 / 退款 / 换货发货）由后续动作处理器推进，本接口只负责 CRUD 与状态机校验。
 */
@RestController
@RequestMapping("/order/after-sale")
@RequiredArgsConstructor
public class OrderAfterSaleController {
    private final OrderAfterSaleService afterSaleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(OrderAfterSale.Type.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(OrderAfterSale.Status.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> reasonTypes = Arrays.stream(OrderAfterSale.ReasonType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> features = Arrays.stream(OrderAfterSale.Feature.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("types", types, "statuses", statuses,
                "reasonTypes", reasonTypes, "features", features);
    }

    @PostMapping("/page")
    public IPage<OrderAfterSaleService.AfterSaleDTO> page(@RequestBody OrderAfterSaleService.PageReq req) {
        return afterSaleService.page(req);
    }

    @PostMapping("/list")
    public List<OrderAfterSaleService.AfterSaleDTO> list(@RequestBody OrderAfterSaleService.ListReq req) {
        return afterSaleService.list(req);
    }

    @PostMapping("/detail")
    public OrderAfterSaleService.AfterSaleDTO detail(@RequestBody OrderAfterSaleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedItems(true);
        return afterSaleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OrderAfterSaleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                                 WebOperator operator) {
        return afterSaleService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody OrderAfterSaleService.StatReq req) {
        return afterSaleService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * <p>
     * 单号留空由后端生成（{@code AS + 雪花ID}）；建单时状态恒为待审核，
     * 明细的退款金额由动作侧 / 前端按申请快照传入，本接口不重算单价 × 数量。
     */
    @Data
    static class UpsertReq {
        Long id;
        String afterSaleNo;
        Long orderId;
        String orderNo;
        Long memberId;
        Long merchantId;
        OrderAfterSale.Type type;
        OrderAfterSale.Status status;
        OrderAfterSale.ReasonType reasonType;
        String reason;
        List<String> images;
        Integer applyQuantity;
        java.math.BigDecimal refundAmount;
        String payNo;

        String returnLogisticsCompany;
        String returnLogisticsNo;
        java.time.LocalDateTime returnTime;
        String exchangeLogisticsCompany;
        String exchangeLogisticsNo;
        java.time.LocalDateTime exchangeSendTime;
        String exchangeOrderNo;

        String auditRemark;
        String cancelReason;
        String remark;

        Set<OrderAfterSale.Feature> enabledFeatures;
        Set<OrderAfterSale.Feature> disabledFeatures;

        /** 售后明细：建单必填；null 表示不修改 */
        List<OrderAfterSaleItem> items;

        public OrderAfterSaleService.UpsertReq toReq(WebOperator operator) {
            return OrderAfterSaleService.UpsertReq.builder()
                    .afterSale(OrderAfterSale.builder()
                            .id(id)
                            .afterSaleNo(afterSaleNo)
                            .orderId(orderId)
                            .orderNo(orderNo)
                            .memberId(memberId)
                            .merchantId(merchantId)
                            .type(type)
                            .status(status)
                            .reasonType(reasonType)
                            .reason(reason)
                            .images(images)
                            .applyQuantity(applyQuantity)
                            .refundAmount(refundAmount)
                            .payNo(payNo)
                            .returnLogisticsCompany(returnLogisticsCompany)
                            .returnLogisticsNo(returnLogisticsNo)
                            .returnTime(returnTime)
                            .exchangeLogisticsCompany(exchangeLogisticsCompany)
                            .exchangeLogisticsNo(exchangeLogisticsNo)
                            .exchangeSendTime(exchangeSendTime)
                            .exchangeOrderNo(exchangeOrderNo)
                            .auditRemark(auditRemark)
                            .cancelReason(cancelReason)
                            .remark(remark)
                            .build())
                    .items(items)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新售后单")
                    .operator(operator)
                    .build();
        }
    }
}
