package io.zz.uc.sso.service;

import io.zz.support.common.enums.DomainType;
import io.zz.uc.sso.login.LoginParam;
import io.zz.uc.sso.login.LoginType;
import io.zz.uc.sso.login.params.RefreshTokenParam;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

public interface LoginService {

    LoginResult login(LoginParam param);

    /**
     * 使用刷新令牌换取新的访问令牌（同时轮换刷新令牌）
     *
     * @param refreshToken 刷新令牌
     * @return 新的访问令牌与刷新令牌
     */
    LoginResult refresh(RefreshTokenParam refreshToken);


    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class LoginResult {
        /**
         * 访问令牌
         */
        String accessToken;
        /**
         * 刷新令牌
         */
        String refreshToken;
        /**
         * 过期时间（秒）
         */
        Integer expiresIn;
        /**
         * 账户ID
         */
        Long accountId;
        /**
         * 账户名
         */
        String accountName;
        /**
         * 关联对象领域类型
         */
        DomainType refType;
        /**
         * 关联对象ID
         */
        Long refId;
        /**
         * 姓名 / 昵称（来自人员主数据）
         */
        String nickName;
        /**
         * 头像（来自人员主数据）
         */
        String avatar;
        /**
         * 客户端编码
         */
        String appCode;
        /**
         * 所属部门ID
         */
        Long orgId;
    }
}
