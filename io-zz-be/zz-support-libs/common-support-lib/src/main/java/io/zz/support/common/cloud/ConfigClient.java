package io.zz.support.common.cloud;

public interface ConfigClient {

    default <T> T getConfig(String code, Class<T> t) {
        return getConfig(code, t, null);
    }

    <T> T getConfig(String code, Class<T> t, T defaultValue);

}
