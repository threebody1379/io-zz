package io.zz.infra.captcha.api;

import io.zz.support.common.web.WebOperator;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 验证码发送/校验对外契约（供 iam 等其它服务引用）。
 * 规则（captcha_rule）与模板（sms_template / email_rule）预先在 server-infra 配置，
 * 调用方只需传 规则编码 + 接收方。
 */
@HttpExchange("lb://infra-server/captcha")
public interface CaptchaApi {

    /**
     * 发送验证码：按规则生成验证码（SMS → 短信模板；EMAIL → 邮件规则）并同步下发
     */
    @PostExchange("/send")
    SendResp send(@RequestBody SendReq req);

    /**
     * 校验验证码：按 规则编码 + 接收方 校验，正确则标记为已使用（一次性）
     */
    @PostExchange("/verify")
    void verify(@RequestBody VerifyReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        @NotEmpty(message = "验证码规则编码(ruleCode)不能为空")
        private String ruleCode;
        @NotEmpty(message = "接收方(recipient)不能为空")
        private String recipient;
        /**
         * 模板渲染参数：系统自动注入 code；可额外带业务参数（如 username），对应模板占位符
         */
        private Map<String, Object> params;
        /**
         * 由业务方传入, 如果传入了则优先使用该验证码
         */
        private String code;
        /**
         * 业务类型（透传给短信/邮件）
         */
        private String bizType;
        /**
         * 业务自定义key，用于限流/追溯（透传）
         */
        private String bizNo;
        private WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class VerifyReq {
        @NotEmpty(message = "验证码规则编码(ruleCode)不能为空")
        private String ruleCode;
        @NotEmpty(message = "接收方(recipient)不能为空")
        private String recipient;
        @NotEmpty(message = "验证码(code)不能为空")
        @Size(min = 4, max = 10, message = "验证码长度不合法")
        private String code;
        private WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendResp {
        /**
         * 验证码记录 id（可追溯）
         */
        private Long id;
        private String ruleCode;
        private String recipient;
        /**
         * 过期时间
         */
        private LocalDateTime expireTime;
        /**
         * 有效期（秒）
         */
        private Long expireSeconds;
        /**
         * 验证码明文：所有发送方式（SMS/EMAIL/EMPTY）均随响应返回，便于调用方自行送达/校验
         */
        private String code;
    }
}
