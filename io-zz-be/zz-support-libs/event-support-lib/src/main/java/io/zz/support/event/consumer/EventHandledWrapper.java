package io.zz.support.event.consumer;

import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.event.Event;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventHandledWrapper {
    Event event;
    EventConsumer.Context consumeContext;

    /** handler的唯一索引, 重试时需要 */
    String handlerKey;
    /** 用于打印日志 */
    String name;

    /** 如果抛出异常则有值 */
    Throwable exception;

    public void doPrintException() {
        if (exception == null) {
            return;
        }
        if (BusinessException.class.isAssignableFrom(exception.getClass()) &&
                !ResultCode.PROCESS_TIMEOUT.getCode().equals(((BusinessException) exception).getCode())) {
            log.warn("MQ, handle warning {}", event, exception);
        } else {
            log.error("MQ, handle error {}", event, exception);
        }
    }
}
