package io.zz.infra.sms.service;

import io.zz.infra.sms.api.SmsApi;
import io.zz.infra.sms.entity.SmsMsg;

import java.util.Set;

public interface SmsService {

    /**
     * 短信入队并标记发送特征：
     * <ul>
     *     <li>SYNC：事务提交后立即同步发送，调用方等待发送完成</li>
     *     <li>ASYNC：入队后由 SMS_MSG_UPSERTED 事件触发发送，接口立即返回</li>
     * </ul>
     */
    void enqueue(SmsApi.SendReq req, Set<SmsMsg.Feature> enableFeatures, String scene);

    /**
     * 根据ids批量发送短信
     */
    void send(Set<Long> ids);

}
