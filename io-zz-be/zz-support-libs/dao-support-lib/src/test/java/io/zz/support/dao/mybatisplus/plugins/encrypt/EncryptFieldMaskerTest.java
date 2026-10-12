package io.zz.support.dao.mybatisplus.plugins.encrypt;

import io.zz.support.common.mask.MaskType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class EncryptFieldMaskerTest {

    @EncryptField(maskType = MaskType.EMAIL)
    private String email;
    @EncryptField(maskType = MaskType.NONE)
    private String note;
    private String name;

    static class MaskTestEntity {
        @EncryptField(maskType = MaskType.EMAIL)
        private String email;
        @EncryptField(maskType = MaskType.NONE)
        private String note;
        private String name;

        MaskTestEntity(String email, String note, String name) {
            this.email = email;
            this.note = note;
            this.name = name;
        }
    }

    @Test
    void mask_shouldMaskByMaskType_andLeaveNoneAndOtherFields() {
        MaskTestEntity entity = new MaskTestEntity("zhangsan@gmail.com", "secret-note", "张三");
        EncryptFieldMasker.mask(entity);
        assertNotEquals("zhangsan@gmail.com", entity.email, "EMAIL 应被打码");
        assertEquals("secret-note", entity.note, "NONE 不应被处理");
        assertEquals("张三", entity.name, "无注解字段不应被处理");
    }

    @Test
    void mask_shouldKeepNullAndEmptyUnchanged() {
        MaskTestEntity nullEmail = new MaskTestEntity(null, "n", "x");
        EncryptFieldMasker.mask(nullEmail);
        assertNull(nullEmail.email);

        MaskTestEntity emptyEmail = new MaskTestEntity("", "n", "x");
        EncryptFieldMasker.mask(emptyEmail);
        assertEquals("", emptyEmail.email);
    }

    @Test
    void mask_shouldReturnSameInstance() {
        MaskTestEntity entity = new MaskTestEntity("a@b.com", "n", "x");
        assertSame(entity, EncryptFieldMasker.mask(entity));
    }
}
