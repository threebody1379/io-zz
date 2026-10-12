package io.zz.infra.captcha.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.infra.sms.utils.MobileUtils;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.toolkit.RateLimitRule;
import io.zz.support.common.utils.RegexUtils;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.function.Predicate;

/**
 * 验证码规则：定义某个业务场景下验证码的发送通道、位数、有效期等。
 */
@Data
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "captcha_rule", autoResultMap = true)
public class CaptchaRule extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 规则编码（唯一键，captcha.rule_code 引用它）
     */
    private String code;

    /**
     * 发送通道
     */
    private Type type;

    /**
     * 内容模板编码（SMS → sms_template.code；EMAIL → email_rule.code）
     */
    private String templateCode;

    /**
     * 验证码位数
     */
    private Integer digit;

    /**
     * 有效期（秒）
     */
    private Long expireSeconds;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private RateLimitRule limitRule;

    private EnableEnum status;

    @Getter
    @AllArgsConstructor

    public enum Type {
        SMS("短信", recipient -> MobileUtils.parseMobile(recipient).isValid()),
        EMAIL("邮件", recipient -> RegexUtils.EMAIL_PATTERN.matcher(recipient).matches()),
        EMPTY("不发送", _ -> true),
        ;
        private final String desc;

        private final Predicate<String> validator;
    }
}
