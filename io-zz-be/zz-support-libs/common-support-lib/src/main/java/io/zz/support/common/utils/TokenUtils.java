package io.zz.support.common.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.UtilityClass;

import javax.crypto.SecretKey;
import java.util.Date;

/**
 * JWT 编解码：登录时签发（uc），网关与业务服务解析出 {@link ZzAccount}。
 * <p>
 * 之所以放在 common-support-lib：网关跑在 WebFlux 上不能依赖 web-support-lib（会带入 Servlet），
 * 而两边的密钥、claims 结构与异常映射必须完全一致，所以共用同一份实现，避免逻辑分叉。
 * jjwt 只以 provided 暴露 API，impl / jackson 由使用方自行引入。
 */
@UtilityClass
public class TokenUtils {

    public TokenDTO encode(ZzAccount account,
                           SecretKey secretKey,
                           Integer expireSecs) {
        long now = System.currentTimeMillis();
        String token = Jwts.builder()
                .subject(String.valueOf(account.getAccountId()))
                .claims(JsonUtil.toMap(JsonUtil.toJsonString(account)))
                .issuedAt(new Date(now))
                .expiration(new Date(now + expireSecs * 1000))
                .signWith(secretKey)
                .compact();
        return TokenDTO.builder()
                .token(token)
                .expireSecs(expireSecs)
                .build();
    }

    /**
     * 解析并验签；过期抛 {@code TOKEN_EXPIRED}，其它非法情况抛 {@code TOKEN_INVALID}
     */
    public ZzAccount decode(String token,
                         SecretKey secretKey) {
        Claims claims;
        try {
            claims = Jwts.parser().verifyWith(secretKey).build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (ExpiredJwtException e) {
            throw ResultCode.TOKEN_EXPIRED.toException();
        } catch (JwtException | IllegalArgumentException e) {
            throw ResultCode.TOKEN_INVALID.toException();
        }
        return JsonUtil.toObject(JsonUtil.toJsonString(claims), ZzAccount.class);
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TokenDTO {
        String token;
        Integer expireSecs;
    }
}
