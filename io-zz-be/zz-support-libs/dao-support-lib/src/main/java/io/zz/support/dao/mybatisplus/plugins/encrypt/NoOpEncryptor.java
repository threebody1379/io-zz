package io.zz.support.dao.mybatisplus.plugins.encrypt;

/**
 * 未开启加密（{@code io.zz.support.dao.encrypt.enable=false}）时的直通实现，明进明出，
 * 让 {@link EncryptInterceptor} 无需到处判空。
 */
public class NoOpEncryptor implements IEncryptor {

    @Override
    public String encrypt(String str) {
        return str;
    }

    @Override
    public String decrypt(String str) {
        return str;
    }
}
