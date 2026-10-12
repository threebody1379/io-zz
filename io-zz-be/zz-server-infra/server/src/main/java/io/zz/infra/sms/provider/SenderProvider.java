package io.zz.infra.sms.provider;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.infra.sms.entity.SmsTemplate;
import io.zz.infra.sms.utils.MobileUtils;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 短信供应商接口。
 * <p>
 * 实现类必须是 prototype 作用域的 Spring Bean，由 {@code sms_provider.type} 经
 * {@link io.zz.infra.sms.entity.SmsProvider#PROVIDER_CONFIG} 映射到实现类后，
 * 由缓存初始化时通过 ApplicationContext 获取实例并调用 {@link #init(Map)} 注入供应商配置。
 */
public interface SenderProvider {

    /**
     * 初始化供应商配置（创建/更新供应商时由缓存加载调用）
     *
     * @param providerConfig 供应商配置（sms_provider.config 反序列化后的 Map）
     */
    void init(Map<String, Object> providerConfig);

    /**
     * 发送短信
     *
     * @param message 短信消息
     * @return 发送结果明细（按手机号逐条返回；供应商未返回明细时由调用方整批视为成功）
     */
    SendResp send(SendReq message);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        String batchId;
        List<String> mobiles;
        @Builder.Default
        String countryCode = MobileUtils.CHINA_COUNTRY_CODE;

        SmsTemplate.SmsType smsType;
        /**
         * 供应商侧模板编码（模板化供应商必填，如阿里云 TemplateCode；取自 SmsTemplate.providers[].msgCode）
         */
        String msgCode;
        /**
         * 供应商侧短信签名（模板化供应商按需，如阿里云 SignName；取自 SmsTemplate.providers[].signName）
         */
        String signName;
        /**
         * 渲染短信内容时的业务参数
         */
        @TableField(typeHandler = Jackson3TypeHandler.class)
        Map<String, Object> contentParams;

        /**
         * 最终渲染后的短信内容
         */
        String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendResp {
        Boolean success;
        String error;

        List<SendRespItem> items;

        @Data
        @Builder
        public static class SendRespItem {
            Boolean success;

            String error;


            String mobile;


            String bizId;
        }
    }
}
