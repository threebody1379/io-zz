package io.zz.support.dao.mybatisplus.plugins.encrypt;

import io.zz.support.common.mask.MaskType;

import java.lang.reflect.Field;

/**
 * 对实体 / DTO 上 {@link EncryptField} 标注的字段做输出掩码（入参需处于解密后的明文状态）。
 * <p>
 * 根据注解的 {@link EncryptField#maskType()} 选择掩码规则（{@link MaskType#NONE} 不处理），
 * 原地修改并返回同一对象。因此调用方应传入独立副本（如 MapStruct 生成的 DTO），避免污染原始实体。
 */
public final class EncryptFieldMasker {

    private EncryptFieldMasker() {
    }

    public static <T> T mask(T entity) {
        if (entity == null) {
            return entity;
        }
        for (Field field : EncryptFieldMeta.encryptFields(entity.getClass())) {
            MaskType maskType = field.getAnnotation(EncryptField.class).maskType();
            if (maskType == MaskType.NONE) {
                continue;
            }
            try {
                Object value = field.get(entity);
                if (value instanceof String raw && !raw.isEmpty()) {
                    field.set(entity, maskType.mask(raw).getMasked());
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("对字段[" + field.getName() + "]打码失败", e);
            }
        }
        return entity;
    }
}
