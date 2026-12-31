package io.zz.ecs.order.fulfill;

import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.service.OrderItemService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 履约路径处理器统一接口：一条 {@link FulfillPath} 一个实现，由
 * {@link FulfillProcessorRegistry} 按 {@link FulfillContext} 的履约路径分发。
 * <p>
 * 一次履约是「一个订单 + 一个业务单号 {@code bizNo} + 同一路径下若干明细」的批次：
 * 例如两个实物商品共用一个包裹发货，会作为一个批次只建一张快递单，
 * 批内每个明细都回填同一个快递单号。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>处理器只做「按本路径建外部单据 / 发放权益凭证」并逐行返回要回填的履约单号与目标行状态，
 *         不写 {@code order_item}、不刷新订单主状态；</li>
 *     <li>单号回填、行状态 CAS 推进与订单主状态刷新由 {@code FulfillExecutor#execute} 统一完成，
 *         某行没有结果表示本行不产生外部单据；</li>
 *     <li>处理器运行在 {@code FulfillExecutor#execute} 的事务内，不在实现里另开事务；</li>
 *     <li>商品类型与履约方式、明细单号的自洽校验统一放 {@link FulfillContext#check()}，各实现不重复判断；</li>
 *     <li>回调侧由 {@link #callback} 把事件翻译成待推进的行状态，公共的 CAS 更新与订单主状态刷新
 *         由 {@link FulfillCallbackExecutor} 统一完成；权益类行已在发起侧同步完成，回调仅用于兼容在途消息。</li>
 * </ul>
 */
public interface FulfillProcessor {

    /** 本实现承担的履约路径，注册中心据此建路由 */
    FulfillPath path();

    /** 发起一批履约，按明细返回各自要回填的履约单号与发放后应推进到的行状态 */
    List<FulfillResult> fulfill(FulfillContext context);

    /**
     * 履约状态回调：把外部单据事件翻译成本路径下「要推进哪些行、推进到什么状态」。
     * <p>
     * 各实现只负责自己的事件解析、状态映射与定位明细；幂等 / 归属 / 订单准入 / CAS 更新 /
     * 刷新订单主状态统一由 {@link FulfillCallbackExecutor} 拿到结果后执行。
     * 返回空列表表示本次事件不需要推进。
     */
    List<FulfillCallbackResult> callback(FulfillCallbackContext context);

    /** 单个明细的履约结果 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FulfillResult {
        /** 订单明细ID（回填 fulfill_no 的行） */
        private Long orderItemId;
        /** 该行要回填的履约单号数组（JSON 数组）；空表示不回填 */
        private List<String> fulfillNos;
        /**
         * 发放完成后本行应推进到的履约状态。
         * 权益凭证类交付在发放完成即视为履约完成，由执行器在同一事务内 CAS 推进；
         * null 表示只回填单号、行状态由后续外部消息回写（快递等待物流签收）。
         */
        private OrderItem.FulfillStatus targetStatus;
    }

    /** 一次履约的批次上下文 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FulfillContext {
        /** 本次履约的业务单号：统一取订单号 {@code order_no} */
        private String bizNo;
        /** 订单主表快照：由 {@code FulfillExecutor} 按 orderId 回查，不用事件里的明细快照 */
        private OrderService.OrderDTO order;
        /** 本批次一并履约的明细（同一路径 + 同一 deliverCode，可能多行） */
        private List<OrderItem> items;

        /** 分流前的统一校验，避免只看商品类型或只看履约方式造成误发权益 / 误建快递单 */
        public void check() {
            Zssert.checkStringNotEmpty(bizNo, ResultCode.INVALID_PARAMS, "履约业务单号不能为空");
            Zssert.checkNonNull(order, "履约订单不能为空");
            Zssert.check(items != null && !items.isEmpty(), ResultCode.INVALID_PARAMS, "履约明细不能为空");
            for (OrderItem item : items) {
                Zssert.checkNonNull(item, "履约明细不能为空");
                SpuSku.ProductType itemType = Optional.ofNullable(item.getItemType()).orElse(SpuSku.ProductType.PHYSICAL);
                SpuSku.DeliveryType deliveryType = item.getDeliveryType();
                Zssert.checkNonNull(deliveryType, ResultCode.INVALID_PARAMS,
                        "订单明细[{}]未维护履约方式", item.getId());
                Zssert.check(itemType.isVirtual() == (deliveryType == SpuSku.DeliveryType.VIRTUAL),
                        ResultCode.INVALID_PARAMS, "订单明细[{}]商品类型[{}]与履约方式[{}]不匹配",
                        item.getId(), itemType, deliveryType);
                Zssert.checkStringNotEmpty(item.getOrderItemNo(), ResultCode.INVALID_PARAMS,
                        "订单明细[{}]未维护明细单号", item.getId());
            }
        }

        /** 本批次的交付编码：分组时保证批内一致，权益规则 / 承运商类型只需解析一次 */
        public String deliverCode() {
            return items.get(0).getDeliverCode();
        }

        /** 本批次覆盖的明细业务单号（快递单 ext 追溯用） */
        public List<String> orderItemNos() {
            return items.stream().map(OrderItem::getOrderItemNo).toList();
        }
    }

    /** 一次履约状态回调的原始事件，由 {@link FulfillCallbackExecutor} 按事件类型构造 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FulfillCallbackContext {
        /** 本次回调所属的履约路径，执行器按事件类型指定 */
        private FulfillPath path;
        /** 履约业务单号（订单号）：快递回调优先按它捞本批次明细 */
        private String bizNo;
        /** 订单ID：存量 / 手工快递单没有 bizNo 时兜底捞行 */
        private Long orderId;
        /** 权益发放来源单号（BENEFIT 路径） */
        private String sourceNo;
        /** 权益编码（BENEFIT 路径） */
        private String benefitCode;
        /** 快递单号（EXPRESS 路径） */
        private String expressOrderNo;
        /** 快递状态（EXPRESS 路径） */
        private ExpressOrder.Status expressStatus;
    }

    /** 回调处理结果：执行器据此统一做 CAS 推进与订单主状态刷新 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FulfillCallbackResult {
        /** 定位到的待推进明细行 */
        private OrderItemService.OrderItemDTO item;
        /** 目标履约状态 */
        private OrderItem.FulfillStatus targetStatus;
        /** 触发本次回调的外部单号，执行器据此校验归属 */
        private String messageNo;
        /** 写入场景备注 */
        private String remark;
    }

    /**
     * 履约路径：订单行 {@link SpuSku.DeliveryType} 到「怎么把货交出去」的唯一映射。
     * <p>
     * 履约方式是对买家展示的交付选项（4 个），路径是实际执行的实现（2 条）：
     * 虚拟权益、门店自提与到店核销都通过发放「线下服务次数权益」交付，合并为 {@link #BENEFIT}；
     * 到店核销发生在权益域，不改变订单行履约状态。
     * 新增履约方式时只需在此挂载路径并实现对应处理器，
     * {@link FulfillProcessorRegistry} 会在启动期校验「每种履约方式都有处理器」。
     */
    @Getter
    enum FulfillPath {
        /** 实物快递：建 tms_express_order，回填单元素数组 [express_order_no] */
        EXPRESS("快递履约", SpuSku.DeliveryType.EXPRESS),
        /**
         * 线下服务次数权益：虚拟商品按 SKU 规则、自提 / 核销行按线下服务次数规则发放 N 份权益，
         * 回填 N 个 member_benefit.code；发放完成即把行置为已完成。
         */
        BENEFIT("权益履约", SpuSku.DeliveryType.VIRTUAL,
                SpuSku.DeliveryType.PICKUP, SpuSku.DeliveryType.VERIFY),
        ;

        private final String desc;
        /** 该路径覆盖的行级履约方式 */
        private final Set<SpuSku.DeliveryType> deliveryTypes;

        FulfillPath(String desc, SpuSku.DeliveryType first, SpuSku.DeliveryType... rest) {
            this.desc = desc;
            this.deliveryTypes = Collections.unmodifiableSet(EnumSet.of(first, rest));
        }

        /** 按行履约方式取路径；未挂载路径的履约方式直接报错，避免静默漏履约 */
        public static FulfillPath of(SpuSku.DeliveryType deliveryType) {
            return Arrays.stream(values())
                    .filter(e -> e.deliveryTypes.contains(deliveryType))
                    .findFirst()
                    .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                            "履约方式[{}]未配置履约路径", deliveryType));
        }
    }
}
