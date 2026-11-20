package io.zz.iam.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.iam.sso.login.LoginType;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 账户登录会话（记录账户登录 / 刷新 token 的设备与时间，刷新时沿用同一条会话）
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_account_session", autoResultMap = true)
public class AccountSession extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属应用ID（登录时按 appCode 解析，落库快照）
     */
    private Long appId;

    /**
     * 应用名称（登录时快照）
     */
    private String appName;

    /**
     * 账号ID
     */
    private Long accountId;

    /**
     * 账户名
     */
    private String accountName;

    /**
     * 会话状态：LOGGED_IN / LOGGED_OUT
     */
    private Status status;

    /**
     * 登录方式
     */
    private LoginType loginType;

    /**
     * 登录IP
     */
    private String loginIp;

    /**
     * 登录平台
     */
    private String loginOs;

    /**
     * 登录设备指纹
     */
    private String loginFingerprint;

    /**
     * 登录版本
     */
    private String loginVersion;

    /**
     * 登录时间
     */
    private LocalDateTime loginTime;

    /**
     * 刷新次数
     */
    private Integer refreshTimes;

    /**
     * 最近一次刷新IP
     */
    private String refreshIp;

    /**
     * 最近一次刷新平台
     */
    private String refreshOs;

    /**
     * 最近一次刷新版本
     */
    private String refreshVersion;

    /**
     * 登录设备指纹
     */
    private String refreshFingerprint;

    /**
     * 最近一次刷新时间
     */
    private LocalDateTime refreshTime;

    /**
     * 退出时间
     */
    private LocalDateTime logoutTime;

    @Getter
    @AllArgsConstructor
    public enum Status {
        LOGGED_IN("已登录"),
        LOGGED_OUT("已退出");
        private final String desc;
    }
}
