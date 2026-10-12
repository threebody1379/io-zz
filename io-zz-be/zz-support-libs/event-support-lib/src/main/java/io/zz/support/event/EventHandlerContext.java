package io.zz.support.event;

import com.google.common.base.Preconditions;
import com.google.common.base.Strings;
import io.zz.support.event.consumer.EventHandledWrapper;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Optional;
import java.util.function.Consumer;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventHandlerContext {
    IEventCode eventCode;
    /** handler的唯一索引, 重试时需要 */
    String handlerKey;
    /** 用于打印日志 */
    String name;
    EventHandler eventHandler;
    /** 消费失败的回调 */
    Consumer<EventHandledWrapper> exceptionHandler;
    /** 消费成功的回调 */
    Consumer<EventHandledWrapper> successHandler;

    public String getName() {
        return Optional.ofNullable(Strings.emptyToNull(name)).orElse(eventHandler.getClass().getSimpleName());
    }

    public void check() {
        Preconditions.checkNotNull(eventCode);
        Preconditions.checkNotNull(eventHandler);
    }
}
