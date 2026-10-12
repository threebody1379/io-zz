package io.zz.infra.captcha.service;

import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 验证码 发送/校验 能力服务：
 * <ul>
 *     <li>send：按规则生成验证码，落库后按通道（SMS/EMAIL）调用短信/邮件同步下发</li>
 *     <li>verify：按 规则 + 接收方 校验验证码，正确则一次性置 USED</li>
 * </ul>
 * 调用方只需传规则编码（captcha_rule.code），模板等在规则中配置。
 */
public interface CaptchaCodeService {

    SendResp send(SendReq sendReq);

    /**
     * 校验正确返回；失败（不存在/过期/错误）抛对应业务异常
     */
    void verify(VerifyReq verifyReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        String ruleCode;
        String recipient;
        Map<String, Object> params;
        String code;
        String bizType;
        String bizNo;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class VerifyReq {
        String ruleCode;
        String recipient;
        String code;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendResp {
        Long id;
        String ruleCode;
        String recipient;
        LocalDateTime expireTime;
        Long expireSeconds;
        /**
         * 验证码明文：所有发送方式（SMS/EMAIL/EMPTY）均随响应返回，便于调用方自行送达/校验
         */
        String code;
    }
}
