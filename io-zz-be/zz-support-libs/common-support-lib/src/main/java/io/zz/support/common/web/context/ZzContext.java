package io.zz.support.common.web.context;

import com.alibaba.ttl.TransmittableThreadLocal;
import io.zz.support.common.exception.ResultCode;
import lombok.Getter;

import java.util.Optional;

@Getter
public class ZzContext {
    private static final TransmittableThreadLocal<ZzAccount> CURRENT_ACCOUNT = new TransmittableThreadLocal<>();
    private static final TransmittableThreadLocal<String> SERVERNAME = new TransmittableThreadLocal<>();

    public static void init(String servername, ZzAccount account) {
        if (account != null) {
            CURRENT_ACCOUNT.set(account);
        }
        SERVERNAME.set(servername);
    }

    public static ZzAccount getAccount() {
        return CURRENT_ACCOUNT.get();
    }

    public static Optional<ZzAccount> getAccountOpt() {
        return Optional.ofNullable(CURRENT_ACCOUNT.get());
    }

    public static ZzAccount getAccountOrThrow() {
        return Optional.ofNullable(CURRENT_ACCOUNT.get()).orElseThrow(ResultCode.TOKEN_INVALID::toException);
    }

    public static String getCallerServername() {
        return SERVERNAME.get();
    }

    public static void clear() {
        CURRENT_ACCOUNT.remove();
        SERVERNAME.remove();
    }
}
