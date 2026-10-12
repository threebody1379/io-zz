package io.zz.infra.captcha.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 验证码记录：一条已下发的验证码（短信/邮件），按 ruleCode + recipient 追溯。
 */
@Data
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "captcha", autoResultMap = true)
public class Captcha extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 规则编码（冗余，便于追溯；对应 captcha_rule.code）
     */
    private String ruleCode;

    /**
     * 接收方：邮箱/手机号
     */
    private String recipient;

    /**
     * 验证码状态
     */
    private Status status;

    /**
     * 验证码
     */
    private String code;

    /**
     * 过期时间
     */
    private LocalDateTime expireTime;


    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("未使用"),
        USED("已使用"),
        EXPIRED("已过期");
        private final String desc;
    }
}
