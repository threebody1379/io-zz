package io.zz.ecs.pay.service;

import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

/**
 * 支付订单写操作：建单与资金 / 状态动作统一走 process 入口。
 * <p>
 * 动作类逻辑按 {@link PayOrderProcessor.Action} 分发到各自的处理器
 * （建单 / 下单 / 付款码 / 查单 / 撤销 / 关单 / 发起退款 / 执行退款），
 * 这些动作全部由外部服务发起；入口只负责加载支付单与操作人，处理器运行在同一事务内。
 * <p>
 * 渠道异步通知、退款后刷新支付单等非外部动作，走 {@link #callback} / {@link #refreshRefundInfo} 独立方法。
 * <p>
 * 查询能力在 {@link PayOrderQueryService}，两者不继承：只读页面 / 任务只注入查询接口，
 * 写操作也不依赖查询模型。
 */
public interface PayOrderService {

    /**
     * 建单 / 更新支付单：<b>支付单唯一的落库入口</b>，状态流转也走这里。
     * <ul>
     *     <li>{@code id} 为空：建单，只落 INIT 单据，金额与渠道在建单时快照；</li>
     *     <li>{@code id} 非空：按非空字段更新，{@link UpsertReq#getAllowedFrom()} 非空时按前置状态做 CAS
     *         （集合取自 {@link PayOrder.Status#getPrev()}）；当前状态已等于目标状态时视为幂等重入，
     *         影响行数为 0 说明状态已被并发推进，返回的支付单是并发后的最新值（调用方按目标状态自行判断）；</li>
     *     <li>特性位按位运算增删，不覆盖并发写入的其它位。</li>
     * </ul>
     * 仅供内部调用（建单是 {@link PayOrderProcessor.Action#CREATE} 的落库实现），不通过 Controller 暴露；
     * 外部统一从 {@link #process} 入口发起。
     */
    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 支付单动作统一入口：校验请求 -> 加载支付单（建单除外）-> 按 {@link ProcessReq#getAction()} 分发处理器。
     * <p>
     * 统一由一个 process 接口承载所有动作（含建单）：动作参数放在 {@link ProcessReq#getParams()}，
     * 各处理器从 {@link PayOrderProcessor.ProcessContext#params(Class)} 解析自己需要的字段；
     * 返回值统一为 {@link PayOrderProcessor.ProcessResult}（success / msg / 动作后的支付单 / data），
     * 各动作的差异化返回值（下单的 payParams、codeUrl，退款的 refund）统一放 data。
     */
    PayOrderProcessor.ProcessResult process(ProcessReq processReq);

    /**
     * 处理渠道异步支付通知（验签 + 幂等 + 状态流转 + 落通知日志）。
     * <p>
     * 回调由渠道触发、不由调用者选择，因此不进入 {@link #process} 的 Action 分发，单独作为入口。
     */
    PayOrderQueryService.PayOrderDTO callback(CallbackReq callbackReq);

    /**
     * 退款后刷新支付单：按已成功的退款单重算已退金额并推进支付单退款状态。
     * <p>
     * 纯内部状态收敛（由执行退款 / 退款通知触发），不由外部服务发起，因此不走 process 分发。
     */
    PayOrderQueryService.PayOrderDTO refreshRefundInfo(Long payOrderId);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /** 待落库的支付单字段：id 为空表示建单，非空表示更新 */
        PayOrder order;

        /** 更新时的 CAS 前置状态：当前状态不在此集合内则不更新（建单忽略，为空表示不限） */
        Set<PayOrder.Status> allowedFrom;

        Set<PayOrder.Feature> enableFeatures;
        Set<PayOrder.Feature> disableFeatures;

        /**
         * 建单时是否允许同一业务单继续开新单（组合支付 / 分次收款）。
         * <p>
         * 默认 false：一个业务单只允许一张成功支付单，重复开单会被拒绝；
         * 订单侧做「部分现金 + 部分扫码」时显式开启，并由业务方保证不超收。
         */
        Boolean allowRepeatedPay;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        PayOrderQueryService.PayOrderDTO order;
    }

    /**
     * 支付单动作请求：所有动作共用一套入参。
     * <p>
     * 只有定位支付单与分发动作需要的字段放在这里，各动作自己的业务参数统一放 {@link #params}，
     * 由处理器自行解析（新增动作不需要改请求模型）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 动作（必填） */
        PayOrderProcessor.Action action;
        /** 支付单ID（与 payNo 二选一；CREATE 无需传、REFUND_EXECUTE 由退款单定位） */
        Long id;
        String payNo;
        /** 动作参数：请求体原样传入，处理器按需解析 */
        Map<String, Object> params;
        WebOperator operator;
    }

    /**
     * 渠道异步支付通知（已由 Controller 归一化为支付中心内部结构）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CallbackReq {
        /** 支付单号 */
        String payNo;
        /** 通知来源渠道编码（与订单渠道不一致时拒绝） */
        String channelCode;
        /** 渠道通知的支付结果 */
        Boolean success;
        /**
         * 是否为渠道关闭通知（如支付宝 TRADE_CLOSED）：
         * 未支付单据置为 CLOSED，已支付单据忽略该通知，避免把已收款订单关掉。
         */
        Boolean closed;
        /** 渠道通知金额 */
        BigDecimal amount;
        /** 渠道侧交易号 */
        String channelOrderNo;
        /** 渠道通知ID（渠道侧唯一，用于幂等） */
        String channelCallbackNo;
        /** 签名（不同渠道取值位置不同，由 Controller 归一化） */
        String sign;
        Map<String, String> headers;
        String body;
        String httpMethod;
        String sourceIp;
        LocalDateTime callbackTime;
    }
}
