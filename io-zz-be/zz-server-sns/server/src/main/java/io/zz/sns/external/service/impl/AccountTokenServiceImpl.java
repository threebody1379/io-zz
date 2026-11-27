package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.dao.AccountTokenMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.AccountToken;
import io.zz.sns.external.service.AccountTokenService;
import io.zz.sns.external.service.BeanConverter;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountTokenServiceImpl extends ServiceImpl<AccountTokenMapper, AccountToken>
        implements AccountTokenService {

    private final BeanConverter beanConverter;

    @Override
    public AccountTokenDTO get(Account account) {
        Zssert.checkNonNull(account, ResultCode.INVALID_PARAMS, "账号不能为空");
        AccountToken token = getOne(Wrappers.<AccountToken>lambdaQuery()
                .eq(AccountToken::getAccountId, account.getId())
                .last("limit 1"));
        return token == null ? null : beanConverter.fromAccountToken(token);
    }

    @Override
    public AccountTokenDTO getValid(Account account) {
        Zssert.checkNonNull(account, ResultCode.INVALID_PARAMS, "账号不能为空");
        AccountToken token = getOne(Wrappers.<AccountToken>lambdaQuery()
                .eq(AccountToken::getAccountId, account.getId())
                .eq(AccountToken::getStatus, AccountToken.TokenStatus.VALID)
                .gt(AccountToken::getExpiresAt, LocalDateTime.now())
                .last("limit 1"));
        return token == null ? null : beanConverter.fromAccountToken(token);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public AccountTokenDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "令牌信息不能为空");
        Zssert.checkNonNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkStringNotEmpty(req.getAccessToken(), ResultCode.INVALID_PARAMS, "访问令牌不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

        AccountToken exist = getOne(Wrappers.<AccountToken>lambdaQuery()
                .eq(AccountToken::getAccountId, req.getAccountId())
                .last("limit 1"));
        if (exist == null) {
            AccountToken token = AccountToken.builder()
                    .accountId(req.getAccountId())
                    .accessToken(req.getAccessToken())
                    .refreshToken(StringUtils.defaultString(req.getRefreshToken()))
                    .tokenType(StringUtils.defaultString(req.getTokenType()))
                    .scope(StringUtils.defaultString(req.getScope()))
                    .expiresAt(req.getExpiresAt())
                    .refreshExpiresAt(req.getRefreshExpiresAt())
                    .status(AccountToken.TokenStatus.VALID)
                    .lastRefreshTime(LocalDateTime.now())
                    .version(0)
                    .creatorId(operator.getOperatorId())
                    .creator(operator.getOperatorName())
                    .modifierId(operator.getOperatorId())
                    .modifier(operator.getOperatorName())
                    .build();
            save(token);
            return beanConverter.fromAccountToken(token);
        }

        // 乐观锁 CAS：并发刷新只有一个写者成功，其他调用方下次重试即可拿到新 token
        UpdateWrapper<AccountToken> updater = Wrappers.<AccountToken>update()
                .eq("id", exist.getId())
                .eq("version", exist.getVersion())
                .set("access_token", req.getAccessToken())
                .set("refresh_token", StringUtils.defaultString(req.getRefreshToken()))
                .set("token_type", StringUtils.defaultString(req.getTokenType()))
                .set("scope", StringUtils.defaultString(req.getScope()))
                .set("expires_at", req.getExpiresAt())
                .set("status", AccountToken.TokenStatus.VALID.name())
                .set("last_refresh_time", LocalDateTime.now())
                .set("last_refresh_error", null)
                .set("version", exist.getVersion() + 1)
                .set("modifier", operator.getOperatorName())
                .set("modifier_id", operator.getOperatorId());
        Zssert.isTrue(update(updater), ResultCode.RUNTIME_EXCEPTION, "令牌刷新并发冲突，请重试");
        return beanConverter.fromAccountToken(getById(exist.getId()));
    }

    @Override
    public void revoke(Account account, WebOperator operator) {
        Zssert.checkNonNull(account, ResultCode.INVALID_PARAMS, "账号不能为空");
        UpdateWrapper<AccountToken> updater = Wrappers.<AccountToken>update()
                .eq("account_id", account.getId())
                .set("status", AccountToken.TokenStatus.REVOKED.name())
                .set("access_token", "")
                .set("modifier", operator == null ? WebOperator.SYS.getOperatorName() : operator.getOperatorName())
                .set("modifier_id", operator == null ? WebOperator.SYS.getOperatorId() : operator.getOperatorId());
        update(updater);
    }
}
