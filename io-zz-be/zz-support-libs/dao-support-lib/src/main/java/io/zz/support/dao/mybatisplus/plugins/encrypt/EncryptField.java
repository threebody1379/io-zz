package io.zz.support.dao.mybatisplus.plugins.encrypt;

import io.zz.support.common.mask.MaskType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注实体字段为敏感字段：无需额外配置，字段会在写库前自动加密、查询返回时自动解密。
 * <p>
 * 用法（只需这一个注解，不要再配 {@code @TableField(typeHandler = ...)}，否则会二次加密）：
 * <pre>{@code
 * public class Account extends UpsertTenantEntity {
 *     @EncryptField(maskType = MaskType.EMAIL)
 *     private String email;
 * }
 * }</pre>
 * 约定与限制：
 * <ul>
 *     <li>字段类型必须是 {@code String}；</li>
 *     <li>写入/更新：明文入库为密文，查询结果自动解密回明文，业务层无感知；</li>
 *     <li>检索：支持 {@code =} / {@code !=} / {@code IN} 等值条件（拦截器会把条件值加密后执行），
 *         不支持 {@code LIKE} 等模糊匹配；底层为确定性加密，相同明文密文相同；</li>
 *     <li>列长度：密文长度约为 {@code (明文字节数 + 16) / 3 * 4}，建表时需预留（如明文 64 字符建议 {@code varchar(128)}）；</li>
 *     <li>历史明文数据：解密失败时保留原值并告警，便于灰度迁移。</li>
 * </ul>
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface EncryptField {

    /**
     * 对外输出时的掩码类型，供上层按需对明文打码
     */
    MaskType maskType() default MaskType.NONE;
}
