package io.zz.support.common.web;

import io.zz.support.common.isolation.OrgDataIsolation;
import io.zz.support.common.isolation.TenantDataIsolation;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

@Getter
@AllArgsConstructor
public enum ZzHeaders {
    ZZ_ACCOUNT_HEADER("Zz-Account", "账户Header", ZzAccount.class),
    TRACE_ID("traceId", "Trace", String.class),
    ZZ_SERVER_HEADER("Zz-Servername", "服务名称Header", String.class),
    ZZ_DATA_ISOLATION("Zz-DataIsolation", "数据隔离, 优先使用ZZ_ACCOUNT_HEADER中的隔离数据 否则使用该Header", OrgDataIsolation.class),
    ;

    private final String header;
    private final String desc;
    private final Class clazz;

    /**
     * 如果是json格式 header带了中文会报错 这里base64下
     * @param s
     * @return
     * @param <T>
     */
    public <T> String encode(T s) {
        if (getClazz() == String.class) {
            return (String) s;
        }
        return Base64.getEncoder().encodeToString(JsonUtil.toJsonString(s).getBytes(StandardCharsets.UTF_8));
    }

    public <T> T decode(String s) {
        if (getClazz() == String.class) {
            return (T) s;
        }
        String decoded = new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8);
        return (T) JsonUtil.toObject(decoded, getClazz());
    }
}
