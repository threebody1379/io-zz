package io.zz.support.dao.mybatisplus.plugins.encrypt;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import lombok.Data;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EncryptInterceptorTest {

    private static final String KEY = "DaSBN/1xWrso06cI0mJcL8YnjbDFK1IvxwKF1UCk+no=";

    private final IEncryptor encryptor = new AESEncryptor(KEY);
    private final EncryptInterceptor interceptor = new EncryptInterceptor(encryptor);

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, "test"), EncryptTestUser.class);
    }

    // ------------------------------------------------------------------ 写入

    @Test
    void shouldEncryptEntityFieldAndRestoreAfterExecute() {
        EncryptTestUser user = new EncryptTestUser();
        user.setEmail("zhangsan@gmail.com");
        user.setNickName("张三");

        List<EncryptInterceptor.Restore> restorations = new ArrayList<>();
        interceptor.encryptEntityFields(user, restorations);

        assertEquals(encryptor.encrypt("zhangsan@gmail.com"), user.getEmail());
        assertEquals("张三", user.getNickName(), "非加密字段不应被处理");
        assertEquals(1, restorations.size());

        restore(restorations);
        assertEquals("zhangsan@gmail.com", user.getEmail(), "SQL 执行后应还原明文, 不能污染调用方的对象");
    }

    @Test
    void shouldSkipEmptyEntityField() {
        EncryptTestUser user = new EncryptTestUser();
        user.setEmail("");
        user.setNickName("张三");

        List<EncryptInterceptor.Restore> restorations = new ArrayList<>();
        interceptor.encryptEntityFields(user, restorations);

        assertEquals("", user.getEmail());
        assertTrue(restorations.isEmpty());

        user.setEmail(null);
        interceptor.encryptEntityFields(user, restorations);
        assertNull(user.getEmail());
    }

    @Test
    void shouldEncryptUpdateSetValue() {
        UpdateWrapper<EncryptTestUser> wrapper = new UpdateWrapper<EncryptTestUser>()
                .setEntityClass(EncryptTestUser.class)
                .set("email", "zhangsan@gmail.com");

        List<EncryptInterceptor.Restore> restorations = new ArrayList<>();
        interceptor.encryptWrapperParams(wrapper, null, restorations);

        assertEquals(encryptor.encrypt("zhangsan@gmail.com"), paramValue(wrapper, "MPGENVAL1"));
        restore(restorations);
        assertEquals("zhangsan@gmail.com", paramValue(wrapper, "MPGENVAL1"));
    }

    // ------------------------------------------------------------------ 查询

    @Test
    void shouldEncryptEqConditionValue() {
        QueryWrapper<EncryptTestUser> wrapper = new QueryWrapper<EncryptTestUser>(EncryptTestUser.class)
                .eq("email", "zhangsan@gmail.com")
                .eq("nick_name", "张三");

        List<EncryptInterceptor.Restore> restorations = new ArrayList<>();
        interceptor.encryptWrapperParams(wrapper, null, restorations);

        assertEquals(encryptor.encrypt("zhangsan@gmail.com"), paramValue(wrapper, "MPGENVAL1"));
        assertEquals("张三", paramValue(wrapper, "MPGENVAL2"), "非加密字段的条件值不应被处理");

        restore(restorations);
        assertEquals("zhangsan@gmail.com", paramValue(wrapper, "MPGENVAL1"));
    }

    @Test
    void shouldEncryptInConditionValues() {
        QueryWrapper<EncryptTestUser> wrapper = new QueryWrapper<EncryptTestUser>(EncryptTestUser.class)
                .in("email", List.of("a@b.com", "c@d.com"));

        List<EncryptInterceptor.Restore> restorations = new ArrayList<>();
        interceptor.encryptWrapperParams(wrapper, null, restorations);

        assertEquals(encryptor.encrypt("a@b.com"), paramValue(wrapper, "MPGENVAL1"));
        assertEquals(encryptor.encrypt("c@d.com"), paramValue(wrapper, "MPGENVAL2"));

        restore(restorations);
        assertEquals("a@b.com", paramValue(wrapper, "MPGENVAL1"));
    }

    @Test
    void shouldNotEncryptLikeConditionValue() {
        QueryWrapper<EncryptTestUser> wrapper = new QueryWrapper<EncryptTestUser>(EncryptTestUser.class)
                .like("email", "zhang");

        interceptor.encryptWrapperParams(wrapper, null, new ArrayList<>());

        assertEquals("%zhang%", paramValue(wrapper, "MPGENVAL1"), "模糊匹配密文无意义, 保持原样");
    }

    // ------------------------------------------------------------------ 返回

    @Test
    void shouldDecryptEntityOnResult() {
        EncryptTestUser user = new EncryptTestUser();
        user.setEmail(encryptor.encrypt("zhangsan@gmail.com"));
        user.setNickName("张三");

        interceptor.decryptObject(user);

        assertEquals("zhangsan@gmail.com", user.getEmail());
        assertEquals("张三", user.getNickName());
    }

    @Test
    void shouldDecryptListResult() {
        EncryptTestUser user = new EncryptTestUser();
        user.setEmail(encryptor.encrypt("zhangsan@gmail.com"));

        interceptor.decryptResult(List.of(user));

        assertEquals("zhangsan@gmail.com", user.getEmail());
    }

    @Test
    void shouldKeepRawValueWhenDecryptFailed() {
        EncryptTestUser user = new EncryptTestUser();
        user.setEmail("legacy-plain-text");

        interceptor.decryptObject(user);

        assertEquals("legacy-plain-text", user.getEmail(), "历史明文数据解密失败时保留原值, 避免整表读不出来");
    }

    // ------------------------------------------------------------------ 辅助

    private static Object paramValue(Object wrapper, String paramName) {
        return SystemMetaObject.forObject(wrapper).getValue("paramNameValuePairs." + paramName);
    }

    private static void restore(List<EncryptInterceptor.Restore> restorations) {
        restorations.forEach(restoration -> {
            try {
                restoration.restore();
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        });
    }

    @Data
    @TableName("t_encrypt_test_user")
    static class EncryptTestUser {
        private Long id;
        @EncryptField
        private String email;
        private String nickName;
    }
}
