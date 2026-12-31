package io.zz.sns.external.service;

import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.AccountToken;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 账号运行时令牌服务：1:1 子表，无 tenant_id，所有入口按父账号收口。
 * <p>
 * 微信 appSecret 放主表，access_token 放本表并缓存；刷新写回走 version CAS。
 */
public interface AccountTokenService {

    /** 按账号取当前令牌（不过滤过期） */
    AccountTokenDTO get(Account account);

    /** 取仍在有效期内的令牌，过期 / 失效返回空 */
    AccountTokenDTO getValid(Account account);

    /** 新增或刷新令牌（CAS 写回） */
    AccountTokenDTO upsert(UpsertReq req);

    /** 撤销令牌：清空明文并标记 REVOKED，强制下次重新获取 */
    void revoke(Account account, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Long accountId;
        String accessToken;
        String refreshToken;
        String tokenType;
        String scope;
        LocalDateTime expiresAt;
        LocalDateTime refreshExpiresAt;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AccountTokenDTO extends AccountToken {
    }
}
