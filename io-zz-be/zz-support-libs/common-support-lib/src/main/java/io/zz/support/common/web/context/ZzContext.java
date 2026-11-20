package io.zz.support.common.web.context;

import com.alibaba.ttl.TransmittableThreadLocal;
import io.zz.support.common.exception.ResultCode;
import lombok.Getter;

import java.util.Optional;

@Getter
public class ZzContext {
    private static final TransmittableThreadLocal<ZzAccount> CURRENT_USER = new TransmittableThreadLocal<>();
    private static final TransmittableThreadLocal<String> SERVERNAME = new TransmittableThreadLocal<>();

    public static void init(String servername, ZzAccount user) {
        if (user != null) {
            CURRENT_USER.set(user);
        }
        SERVERNAME.set(servername);
    }

    public static ZzAccount getUser() {
        return CURRENT_USER.get();
    }

    public static Optional<ZzAccount> getUserOpt() {
        return Optional.ofNullable(CURRENT_USER.get());
    }

    public static ZzAccount getUserOrThrow() {
        return Optional.ofNullable(CURRENT_USER.get()).orElseThrow(ResultCode.TOKEN_INVALID::toException);
    }

    public static String getCallerServername() {
        return SERVERNAME.get();
    }

    public static void clear() {
        CURRENT_USER.remove();
        SERVERNAME.remove();
    }
}
