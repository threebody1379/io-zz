package io.zz.sns.im.processor;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 处理器路由：启动期按 Action 装配「操作 → 唯一处理器」，每个 Action 必须有且只有一个实现；
 * 运行期只做分发，避免漏配处理器时在请求阶段才暴露。
 *
 * @param <A> 操作枚举
 * @param <P> 处理器类型
 */
public abstract class AbstractImProcessorRegistry<A extends Enum<A>, P extends ImProcessor<A>> {

    private final Map<A, P> processors = new HashMap<>();

    protected AbstractImProcessorRegistry(List<P> beans, Class<A> actionType) {
        for (P processor : beans) {
            A action = processor.action();
            Zssert.checkNonNull(action, ResultCode.INVALID_PARAMS,
                    "处理器[{}]未声明 Action", processor.getClass().getSimpleName());
            P exists = processors.putIfAbsent(action, processor);
            Zssert.check(exists == null, ResultCode.INVALID_PARAMS,
                    "Action[{}]存在多个处理器: {} / {}", action,
                    exists == null ? null : exists.getClass().getSimpleName(),
                    processor.getClass().getSimpleName());
        }
        for (A action : actionType.getEnumConstants()) {
            Zssert.checkNonNull(processors.get(action), ResultCode.INVALID_PARAMS,
                    "Action[{}]未配置处理器", action);
        }
    }

    @SuppressWarnings("unchecked")
    public <T> T execute(A action, Object... args) {
        P processor = processors.get(action);
        Zssert.checkNonNull(processor, ResultCode.INVALID_PARAMS, "Action[{}]未配置处理器", action);
        return (T) processor.process(args);
    }
}
