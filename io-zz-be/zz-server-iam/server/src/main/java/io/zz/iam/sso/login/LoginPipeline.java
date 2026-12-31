package io.zz.iam.sso.login;

import io.zz.iam.app.service.AppService;
import io.zz.iam.account.entity.AccountSession;
import io.zz.iam.account.service.AccountService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 登录流水线：LoadApp -> LoadAccount -> Verify -> LoadRefDomain -> UpsertSession -> BuildJwtToken
 */
public interface LoginPipeline {

    void login(LoginContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class LoginContext<T extends LoginParam> {
        /**
         * 登录参数
         */
        T param;

        /**
         * 登录的应用
         */
        AppService.AppDTO app;

        /**
         * 登录账户
         */
        AccountService.AccountDTO account;

        /**
         * 按账号领域类型装配的领域数据（如企业内部员工的组织与数据范围），平铺后签发进令牌
         */
        Map<String, Object> domainData;

        /**
         * 领域主体名称（如人员姓名），由领域 loader 从主数据装配，供令牌与登录结果使用
         */
        String nickName;

        /**
         *
         */
        AccountSession accountSession;

        /**
         * 以下是返回
         */
        Token token;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class Token {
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
    }
}
