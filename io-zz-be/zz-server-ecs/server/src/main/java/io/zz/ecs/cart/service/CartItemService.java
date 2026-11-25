package io.zz.ecs.cart.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.cart.entity.CartItem;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 购物车：会员按门店聚合的选购暂存，是下单的唯一来源。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 * 预结算（{@link #settle}）与下单复用同一套计算（SKU 快照 + 行履约方式解析 + 运费占位 0 + 优惠透传），
 * 保证「结算预览」与「实际下单」口径一致。
 */
public interface CartItemService {

    IPage<CartItemDTO> page(PageReq pageReq);

    List<CartItemDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 加购 / 改购：无 id 时按（会员,门店,商品SKU,履约方式覆盖）去重并累加数量，否则按 id 更新该行。
     */
    UpsertDTO upsert(UpsertReq upsertReq);

    /** 勾选 / 取消勾选指定购物车项（仅当前会员名下） */
    void select(SelectReq selectReq);

    /** 删除指定购物车项（仅当前会员名下） */
    void remove(RemoveReq removeReq);

    /**
     * 清空：指定 ids 时清除这些项（下单成功后调用），否则按会员（可限定门店）全部清除。
     */
    void clear(ClearReq clearReq);

    /** 预结算：复用与下单同一套计算，返回明细与应付预览（只读，不改购物车） */
    SettleDTO settle(SettleReq settleReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        /** 主键集合（IN） */
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        /** 会员ID（必填，购物车按会员隔离） */
        Long memberId;
        /** 门店ID */
        Long storeId;
        /** 商品SKU ID */
        Long skuId;
        /** 是否只返回已勾选项 / 未勾选项（特性位 SELECTED 过滤，非 DB 列） */
        @CriteriaField(ignore = true)
        Boolean selected;
        /** 是否回填 SKU 概要（名称 / 编码 / 图片 / 售价 / 可用履约方式），列表默认不开 */
        @CriteriaField(ignore = true)
        Boolean needSku;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<CartItem, Long>> orderByAsc;

        public QueryWrapper<CartItem> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, CartItem.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        CartItem cartItem;
        Set<CartItem.Feature> enableFeatures;
        Set<CartItem.Feature> disableFeatures;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SelectReq {
        List<Long> ids;
        boolean selected;
        Long memberId;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RemoveReq {
        List<Long> ids;
        Long memberId;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ClearReq {
        Long memberId;
        /** 可选：限定门店清空 */
        Long storeId;
        /** 可选：仅清除指定项（下单成功后调用） */
        List<Long> ids;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SettleReq {
        Long memberId;
        Long storeId;
        /** 指定结算项；为空则结算该会员该门店下全部已勾选项 */
        List<Long> cartItemIds;
        /** 收货地址（影响行履约方式推导与快递必填校验）；可空 */
        Long receiverAddressId;
        /** 优惠透传（仅预览展示，不影响购物车；可与下单透传口径保持一致） */
        List<DiscountDTO> discounts;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        CartItemDTO cartItem;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class CartItemDTO extends CartItem {
        /** SKU 概要（needSku 时回填） */
        SpuSkuSummaryDTO skuSummary;

        public boolean isSelected() {
            return CartItem.Feature.SELECTED.isEnabled(getFeature());
        }

        public Set<CartItem.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(CartItem.Feature.values(), getFeature());
        }
    }

    /** SKU 概要（购物车列表按需回填，避免前端二次联表） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SpuSkuSummaryDTO {
        Long skuId;
        String name;
        String code;
        String image;
        BigDecimal price;
        SpuSku.ProductType itemType;
        List<SpuSku.DeliveryType> deliveryMethods;
    }

    /** 预结算明细行：与下单快照同源（SKU 快照 + 行履约方式解析） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SettleItemDTO {
        Long cartItemId;
        Long skuId;
        Long spuId;
        String name;
        String code;
        String image;
        BigDecimal price;
        SpuSku.ProductType itemType;
        Integer quantity;
        BigDecimal amount;
        SpuSku.DeliveryType deliveryType;
        /** 行级承运商覆盖（空表示按启用档案解析） */
        LogisticsSupplier.Type supplierType;
        String deliverCode;
        String remark;
    }

    /** 优惠透传项（预览展示用，字段对齐 order_discount 的语义，类型/承担方用字符串透传） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DiscountDTO {
        String type;
        String bearer;
        BigDecimal amount;
        String name;
    }

    /** 收货地址快照（预结算展示用） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ReceiverAddressDTO {
        Long id;
        String receiverName;
        String receiverPhone;
        String province;
        String provinceCode;
        String city;
        String cityCode;
        String district;
        String districtCode;
        String town;
        String townCode;
        String detail;
    }

    /** 预结算结果：明细 + 运费(占位0) + 优惠(透传) + 应付 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SettleDTO {
        Long memberId;
        Long storeId;
        List<SettleItemDTO> items;
        ReceiverAddressDTO receiverAddress;
        BigDecimal freightAmount;
        List<DiscountDTO> discounts;
        BigDecimal discountAmount;
        BigDecimal itemAmount;
        BigDecimal totalAmount;
        BigDecimal payAmount;
    }
}
