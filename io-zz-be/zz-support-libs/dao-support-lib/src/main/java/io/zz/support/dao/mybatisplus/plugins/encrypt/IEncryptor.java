package io.zz.support.dao.mybatisplus.plugins.encrypt;

/**
 * 字段加解密器。
 * <p>
 * 由 {@link EncryptInterceptor} 在 SQL 执行前后调用：
 * <ul>
 *     <li>写入/更新：实体、{@code Wrapper} 条件值中的明文 → {@link #encrypt(String)}；</li>
 *     <li>查询返回：结果实体中被 {@link EncryptField} 标注的密文 → {@link #decrypt(String)}。</li>
 * </ul>
 * 要求加密结果确定性（同一明文恒定得到同一密文），否则加密字段无法做等值检索。
 *
 * @author yejunxi 2022/09/23
 */
public interface IEncryptor {

    String encrypt(String str);

    String decrypt(String str);
}
