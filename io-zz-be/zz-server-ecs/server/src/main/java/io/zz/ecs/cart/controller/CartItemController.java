package io.zz.ecs.cart.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.cart.entity.CartItem;
import io.zz.ecs.cart.service.CartItemService;
import io.zz.ecs.goods.entity.Sku;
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
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 购物车接口：加购 / 改购 / 勾选 / 删除 / 清空 + 列表 + 预结算。
 * 购物车是下单的唯一来源：预结算（/cart/settle）与 order 的 CREATE 复用同一套计算；
 * 下单时由 order CREATE 动作传 cartItemIds，后端解析并生成订单（成功后清空对应项）。
 */
@RestController
@RequestMapping("/cart")
@RequiredArgsConstructor
public class CartItemController {
    private final CartItemService cartItemService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(CartItem.Feature.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> deliveryTypes = Arrays.stream(Sku.DeliveryType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("features", features, "deliveryTypes", deliveryTypes);
    }

    @PostMapping("/page")
    public IPage<CartItemService.CartItemDTO> page(@RequestBody CartItemService.PageReq req) {
        return cartItemService.page(req);
    }

    @PostMapping("/list")
    public List<CartItemService.CartItemDTO> list(@RequestBody CartItemService.ListReq req) {
        return cartItemService.list(req);
    }

    @PostMapping("/detail")
    public CartItemService.CartItemDTO detail(@RequestBody CartItemService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return cartItemService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public CartItemService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return cartItemService.upsert(req.toReq(operator));
    }

    @PostMapping("/select")
    public void select(@RequestBody @Validated SelectReq req, WebOperator operator) {
        cartItemService.select(req.toReq(operator));
    }

    @PostMapping("/remove")
    public void remove(@RequestBody @Validated RemoveReq req, WebOperator operator) {
        cartItemService.remove(req.toReq(operator));
    }

    @PostMapping("/clear")
    public void clear(@RequestBody @Validated ClearReq req, WebOperator operator) {
        cartItemService.clear(req.toReq(operator));
    }

    @PostMapping("/settle")
    public CartItemService.SettleDTO settle(@RequestBody @Validated SettleReq req) {
        return cartItemService.settle(req.toReq());
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody CartItemService.StatReq req) {
        return cartItemService.stat(req);
    }

    /** 加购 / 改购：无 id 按（会员,门店,商品,履约方式）去重累加，有 id 更新该行 */
    @Data
    static class UpsertReq {
        Long id;
        Long memberId;
        Long storeId;
        Long skuId;
        Integer quantity;
        Sku.DeliveryType deliveryType;
        String remark;

        public CartItemService.UpsertReq toReq(WebOperator operator) {
            return CartItemService.UpsertReq.builder()
                    .cartItem(CartItem.builder()
                            .id(id)
                            .memberId(memberId)
                            .storeId(storeId)
                            .skuId(skuId)
                            .quantity(quantity)
                            .deliveryType(deliveryType)
                            .remark(remark)
                            .build())
                    .scene("更新购物车")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SelectReq {
        List<Long> ids;
        boolean selected;
        Long memberId;

        public CartItemService.SelectReq toReq(WebOperator operator) {
            return CartItemService.SelectReq.builder()
                    .ids(ids)
                    .selected(selected)
                    .memberId(memberId)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class RemoveReq {
        List<Long> ids;
        Long memberId;

        public CartItemService.RemoveReq toReq(WebOperator operator) {
            return CartItemService.RemoveReq.builder()
                    .ids(ids)
                    .memberId(memberId)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ClearReq {
        Long memberId;
        Long storeId;
        List<Long> ids;

        public CartItemService.ClearReq toReq(WebOperator operator) {
            return CartItemService.ClearReq.builder()
                    .memberId(memberId)
                    .storeId(storeId)
                    .ids(ids)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SettleReq {
        Long memberId;
        Long storeId;
        List<Long> cartItemIds;
        Long receiverAddressId;
        List<DiscountReq> discounts;

        public CartItemService.SettleReq toReq() {
            List<CartItemService.DiscountDTO> discountDTOs = discounts == null ? null
                    : discounts.stream().filter(Objects::nonNull).map(d -> CartItemService.DiscountDTO.builder()
                            .type(d.type)
                            .bearer(d.bearer)
                            .amount(d.amount)
                            .name(d.name)
                            .build()).collect(Collectors.toList());
            return CartItemService.SettleReq.builder()
                    .memberId(memberId)
                    .storeId(storeId)
                    .cartItemIds(cartItemIds)
                    .receiverAddressId(receiverAddressId)
                    .discounts(discountDTOs)
                    .build();
        }
    }

    @Data
    static class DiscountReq {
        String type;
        String bearer;
        java.math.BigDecimal amount;
        String name;
    }
}
