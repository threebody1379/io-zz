package io.zz.infra.mcs.provider;

import io.zz.infra.mcs.entity.McsRule;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 消息渠道发送提供方：按 {@link McsRule.PushType} 路由，每种渠道一个实现类。
 * <p>
 * 由 {@link SendMcsMsgHandler} 消费 MCS_MSG_UPSERTED 事件时调用：
 * 先为渠道落 PENDING 日志，再 send() 按 {@link SendResp} 回写日志状态。
 */
public interface McsSenderProvider {
    /**
     * 发送该渠道
     */
    SendResp send(SendReq sendReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        /**
         * 收件人账户ID
         */
        Long accountId;
        /**
         * 收件人手机号（SMS 渠道必填，由消息 params 携带）
         */
        String phone;
        /**
         * 收件人邮箱（邮件渠道预留）
         */
        String email;
        /**
         * 渠道侧规则码：SMS = 短信模板编码（SmsTemplate.code），取自已启用渠道的规则配置
         */
        String ruleCode;
        /**
         * 渲染后的消息正文
         */
        String content;
        /**
         * 渲染参数（留档/渠道侧二次渲染）
         */
        Map<String, Object> params;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendResp {
        /**
         * 是否成功：false → 日志置 FAILED
         */
        boolean success;
        /**
         * 发送结果是否异步：true → 提交成功但结果异步到达（渠道回执/用户已读），日志置 PUSHED 等待确认；
         * false 且 success → 同步完成，日志直接置 CONFIRMED
         */
        boolean async;
    }
}
