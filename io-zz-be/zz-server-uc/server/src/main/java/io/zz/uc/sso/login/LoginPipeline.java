package io.zz.uc.sso.login;

import io.zz.support.common.enums.DataScopeEnum;
import io.zz.uc.app.service.AppService;
import io.zz.uc.account.entity.AccountSession;
import io.zz.uc.account.service.AccountService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

/**
 * 登录流水线：LoadApp -> LoadAccount -> Verify -> LoadRefDomain -> UpsertSession -> LoadDataScope -> BuildJwtToken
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
         * 按账号 refType 装配的领域主体（如 PersonApi.PersonVO，后续可为会员信息）
         */
        Object domainData;

        /**
         *
         */
        AccountSession accountSession;

        /**
         * 数据权限主范围（取所有角色中权限最宽者）
         */
        DataScopeEnum dataScope;


        /**
         * 可访问的部门ids
         */
        Set<Long> allowOrgIds;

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
