package io.zz.infra.sms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.infra.sms.provider.SenderProvider;
import io.zz.infra.sms.provider.aliyun.AliyunSenderProvider;
import io.zz.infra.sms.provider.mock.MockSenderProvider;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 短信供应商配置（如 Mock 模拟 / 阿里云短信 / 腾讯云短信 等）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sms_provider", autoResultMap = true)
public class SmsProvider extends UpsertTenantEntity {
    /**
     * 类型 -> 该类型短信供应商的结构化配置类（init 前由该映射把 config 转成对应配置对象）与 Provider 实现类。
     */
    public static final Map<SmsProviderType, SmsProviderConfig> PROVIDER_CONFIG = Map.of(
            SmsProviderType.MOCK, SmsProviderConfig.builder()
                    .configClass(MockConfig.class)
                    .providerClass(MockSenderProvider.class)
                    .build(),
            SmsProviderType.ALIYUN, SmsProviderConfig.builder()
                    .configClass(AliyunConfig.class)
                    .providerClass(AliyunSenderProvider.class)
                    .build()
    );

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 配置名称（展示用）
     */
    private String name;

    /**
     * 供应商编码（唯一键，sms_template.providers[].code 引用它）
     */
    private String code;

    /**
     * 短信供应商类型（如 MOCK / ALIYUN / TENCENT），决定 Provider 实现类与 config 结构
     */
    private SmsProviderType type;

    /**
     * 供应商配置（按 type 对应的结构存放，如 MOCK 走 MockConfig：failRate）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    @Getter
    @AllArgsConstructor
    public enum SmsProviderType {
        MOCK("Mock 模拟"),
        ALIYUN("阿里云短信"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SmsProviderConfig {
        /**
         * 该类型短信供应商的结构化配置类（init 前由 {@link #PROVIDER_CONFIG} 映射把 config 转成该类型对象）
         */
        Class<?> configClass;
        /**
         * 实现 Provider 接口的类（prototype Spring Bean，按 class 从容器获取）
         */
        Class<? extends SenderProvider> providerClass;
    }

    /**
     * Mock 模拟短信供应商的配置。
     * 必须是 static 内部类：Jackson 反序列化非静态成员类需要外部类实例，会失败。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MockConfig {
        /**
         * 模拟发送失败的概率（0-100），用于测试降级/重试链路；为空时始终成功
         */
        private Integer failRate;
    }

    /**
     * 阿里云短信供应商配置（全局凭据；签名与模板编码在模板 providers 上按模板配置）。
     * 必须是 static 内部类：Jackson 反序列化非静态成员类需要外部类实例，会失败。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AliyunConfig {
        /**
         * AccessKey ID
         */
        private String accessKeyId;

        /**
         * AccessKey Secret（敏感字段，建议加密落库）
         */
        private String accessKeySecret;

        /**
         * 服务接入点（可选，默认 dysmsapi.aliyuncs.com）
         */
        private String endpoint;
    }
}
