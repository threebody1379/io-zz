package io.zz.wms.core.processor.impl;

import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.processor.StockProcessorSupport;

/**
 * 库存处理器基类：统一持有公共支撑（CAS、快照、流水与事件），子类只做动作本身的校验与编排。
 */
public abstract class AbstractStockProcessor implements StockProcessor {

    protected final StockProcessorSupport support;

    protected AbstractStockProcessor(StockProcessorSupport support) {
        this.support = support;
    }
}
