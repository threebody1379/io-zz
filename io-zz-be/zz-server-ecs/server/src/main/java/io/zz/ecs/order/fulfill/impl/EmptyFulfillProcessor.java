package io.zz.ecs.order.fulfill.impl;

import io.zz.ecs.order.fulfill.FulfillProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 空履约：门店自提 / 到店核销当前不产生外部单据、不回填 {@code fulfill_no}、不推进行状态。
 * <p>
 * 保留显式实现而不是在编排层 {@code switch} 掉，是为了让每条履约路径都有统一入口；
 * 整批明细直接返回空结果，执行器跳过回填。待自提 / 核销消息接入后，
 * 只改本实现与对应回传链路即可，分发逻辑无需变动。
 */
@Slf4j
@Component
public class EmptyFulfillProcessor implements FulfillProcessor {

    @Override
    public FulfillProcessor.FulfillPath path() {
        return FulfillProcessor.FulfillPath.EMPTY;
    }

    @Override
    public List<FulfillResult> fulfill(FulfillContext context) {
        log.debug("空履约跳过：无外部单据, bizNo={}, itemCount={}",
                context.getBizNo(), context.getItems().size());
        return List.of();
    }

    /** 空履约暂无外部单据消息，待核销 / 自提消息接入后在本实现里返回待推进的行状态 */
    @Override
    public List<FulfillCallbackResult> callback(FulfillCallbackContext context) {
        return List.of();
    }
}
