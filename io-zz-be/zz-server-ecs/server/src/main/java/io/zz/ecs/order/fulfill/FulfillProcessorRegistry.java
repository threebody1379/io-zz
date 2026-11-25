package io.zz.ecs.order.fulfill;

import io.zz.ecs.goods.entity.SpuSku;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 履约路径注册中心：把 {@link FulfillProcessor} 按 {@link FulfillProcessor.FulfillPath} 装配成
 * 「路径 → 处理器」的路由，供 {@link FulfillExecutor#execute} 按批次调用。
 * <p>
 * 启动时一次性构建并校验：一条路径只能有一个实现、每条路径都要有实现、
 * 每个 {@link SpuSku.DeliveryType} 都要能落到实现。新增履约方式却漏了处理器时在启动期报错，
 * 而不是等订单进来后静默跳过履约。
 * <p>
 * 每次分发前校验整个批次只落在一条路径上，避免把不同路径的明细混进同一个包裹。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FulfillProcessorRegistry {

    private final List<FulfillProcessor> processors;

    /** 履约路径 → 路径实现；启动期校验全覆盖后不再变更 */
    private Map<FulfillProcessor.FulfillPath, FulfillProcessor> processorMap = Map.of();

    @PostConstruct
    void initProcessors() {
        Map<FulfillProcessor.FulfillPath, FulfillProcessor> byPath =
                new EnumMap<>(FulfillProcessor.FulfillPath.class);
        for (FulfillProcessor processor : processors) {
            Zssert.checkNonNull(processor.path(), ResultCode.INVALID_PARAMS,
                    "履约处理器[{}]未声明履约路径", processor.getClass().getSimpleName());
            FulfillProcessor exists = byPath.putIfAbsent(processor.path(), processor);
            Zssert.check(exists == null, ResultCode.INVALID_PARAMS,
                    "履约路径[{}]存在多个处理器: {} / {}", processor.path(),
                    exists == null ? null : exists.getClass().getSimpleName(),
                    processor.getClass().getSimpleName());
        }
        for (FulfillProcessor.FulfillPath path : FulfillProcessor.FulfillPath.values()) {
            Zssert.checkNonNull(byPath.get(path), ResultCode.INVALID_PARAMS,
                    "履约路径[{}]未配置处理器", path);
        }
        for (SpuSku.DeliveryType type : SpuSku.DeliveryType.values()) {
            FulfillProcessor.FulfillPath path = FulfillProcessor.FulfillPath.of(type);
            Zssert.checkNonNull(byPath.get(path), ResultCode.INVALID_PARAMS,
                    "履约方式[{}]对应路径[{}]未配置处理器", type, path);
        }
        processorMap = Collections.unmodifiableMap(byPath);
        log.info("履约路径处理器装配完成: {}", byPath.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue().getClass().getSimpleName())
                .collect(Collectors.joining(", ")));
    }

    /** 统一校验后按批次所属路径分发，返回逐行的履约结果 */
    public List<FulfillProcessor.FulfillResult> fulfill(FulfillProcessor.FulfillContext context) {
        Zssert.checkNonNull(context, "履约上下文不能为空");
        context.check();
        Set<FulfillProcessor.FulfillPath> paths = context.getItems().stream()
                .map(e -> FulfillProcessor.FulfillPath.of(e.getDeliveryType()))
                .collect(Collectors.toSet());
        Zssert.check(paths.size() == 1, ResultCode.INVALID_PARAMS,
                "一次履约只能包含同一条履约路径的明细: bizNo={}", context.getBizNo());
        FulfillProcessor.FulfillPath path = paths.iterator().next();
        FulfillProcessor processor = processorMap.get(path);
        if (processor == null) {
            throw ResultCode.INVALID_PARAMS.toException("履约路径[{}]暂未接入履约处理器", path);
        }
        log.debug("履约批次按路径发起: bizNo={}, path={}, itemCount={}, processor={}",
                context.getBizNo(), path, context.getItems().size(),
                processor.getClass().getSimpleName());
        return processor.fulfill(context);
    }

    /** 履约状态回调分发：按事件指定的路径交给对应实现解析，返回待推进的明细状态 */
    public List<FulfillProcessor.FulfillCallbackResult> process(FulfillProcessor.FulfillCallbackContext context) {
        Zssert.checkNonNull(context, "履约回调上下文不能为空");
        Zssert.checkNonNull(context.getPath(), ResultCode.INVALID_PARAMS, "履约回调未指定履约路径");
        FulfillProcessor processor = processorMap.get(context.getPath());
        if (processor == null) {
            throw ResultCode.INVALID_PARAMS.toException("履约路径[{}]暂未接入回调处理器", context.getPath());
        }
        log.debug("履约状态回调按路径分发: path={}, bizNo={}, processor={}",
                context.getPath(), context.getBizNo(), processor.getClass().getSimpleName());
        return processor.callback(context);
    }
}
