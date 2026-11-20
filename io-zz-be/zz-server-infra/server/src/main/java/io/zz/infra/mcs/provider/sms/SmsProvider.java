package io.zz.infra.mcs.provider.sms;

import io.zz.infra.mcs.provider.McsSenderProvider;
import io.zz.infra.sms.api.SmsApi;
import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.service.SmsService;
import io.zz.infra.sms.utils.MobileUtils;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * 短信渠道：调用短信模块（同进程注入 {@link SmsService}）按短信模板发送。
 * <p>
 * 短信模板编码取自已启用渠道的 ruleCode（即 SmsTemplate.code）。入队成功即认为已提交
 * 短信模块（平台回执/重试由短信模块内部异步管理），返回 async = true；
 * 模板不存在/禁用、手机号缺失或非法等直接返回失败。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SmsProvider implements McsSenderProvider {

    private final SmsService smsService;

    @Override
    public SendResp send(SendReq sendReq) {
        String phone = sendReq.getPhone();
        if (StringUtils.isBlank(phone) || !MobileUtils.parseMobile(phone).isValid()) {
            log.warn("mcs sms send skipped for missing/invalid phone: accountId={}, ruleCode={}, phone={}",
                    sendReq.getAccountId(), sendReq.getRuleCode(), phone);
            return SendResp.builder().success(false).build();
        }
        smsService.enqueue(SmsApi.SendReq.builder()
                        .code(sendReq.getRuleCode())
                        .mobiles(List.of(phone))
                        .params(sendReq.getParams())
                        .bizType("MCS")
                        .bizNo(String.valueOf(sendReq.getAccountId()))
                        .operator(WebOperator.SYS)
                        .build(),
                Set.of(SmsMsg.Feature.ASYNC), "MCS渠道短信发送");
        return SendResp.builder()
                .success(true)
                .async(true)
                .build();

    }
}
