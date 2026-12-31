package io.zz.support.event;


import io.zz.support.common.utils.TraceUtils;
import io.zz.support.common.web.ZzHeaders;

public class EventHeaders {
    /** eventCode */
    public static final String EVENT_CODE = "eventCode";

    /** 指定消费者的handlerKey. 多个逗号分割, eg: CreateAccountHandler,UpdateAccountHandler */
    public static final String TRIGGER_HANDLER_KEYS = "triggerHandlerKeys";

    /** 重试次数, 数字 */
    public static final String RETRY_COUNT = "retryCount";

    public static final String TRACE_ID = ZzHeaders.TRACE_ID.getHeader();

    public static final String TENANT_ID = "tenantId";
}
