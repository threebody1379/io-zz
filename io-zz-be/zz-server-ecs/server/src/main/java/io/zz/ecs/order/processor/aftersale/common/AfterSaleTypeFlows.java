package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.support.common.exception.ResultCode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 售后类型流程注册表：构造时收集各流程包里的 {@link AfterSaleTypeFlow} 实现，按类型索引。
 * <p>
 * 通用动作处理器只依赖本注册表，不再直接注入某个具体流程类，也不再对 {@code Type} 做 switch；
 * 重复类型在启动期就因 {@code toMap} 冲突直接失败，避免运行期串流程。
 */
@Component
public class AfterSaleTypeFlows {

    private final Map<OrderAfterSale.Type, AfterSaleTypeFlow> flows;

    public AfterSaleTypeFlows(List<AfterSaleTypeFlow> flowList) {
        this.flows = flowList.stream()
                .collect(Collectors.toMap(AfterSaleTypeFlow::type, Function.identity()));
    }

    public AfterSaleTypeFlow of(OrderAfterSale.Type type) {
        return Optional.ofNullable(flows.get(type))
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                        "售后类型[{}]未配置流程处理器", type));
    }
}
