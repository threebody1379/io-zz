package io.zz.uc.account.dao;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.support.dao.mybatisplus.plugins.encrypt.IEncryptor;
import io.zz.uc.account.entity.Account;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AccountMapper} CRUD 用例，同时覆盖 {@code @EncryptField} 加密字段（{@code Account#email}）的行为：
 * <ul>
 *     <li>insert：明文不落库，读取时解密回明文；</li>
 *     <li>update：按明文更新，密文同步刷新；</li>
 *     <li>select：可直接用明文做等值检索（条件值自动加密）；</li>
 *     <li>delete：物理删除后查不到。</li>
 * </ul>
 */
@SpringBootTest
class AccountMapperTest {

    @Autowired
    private AccountMapper userMapper;

    @Autowired
    private IEncryptor encryptor;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        createdIds.forEach(userMapper::deleteById);
        createdIds.clear();
    }

    /**
     * 新增：邮箱以密文落库，读取解密回明文，且内存中的实体不被密文污染
     */
    @Test
    void insert_shouldEncryptEmailAndDecryptOnRead() {
        String email = "zhangsan@gmail.com";
        Account user = newUser(email);

        assertEquals(1, userMapper.insert(user));
        assertNotNull(user.getId());
        assertEquals(email, user.getEmail(), "写入后实体应保留明文");

        String cipherText = rawEmail(user.getId());
        assertNotEquals(email, cipherText, "邮箱不应以明文落库");
        assertEquals(email, encryptor.decrypt(cipherText));

        Account db = userMapper.selectById(user.getId());
        assertNotNull(db);
        assertEquals(email, db.getEmail());
        assertEquals(user.getUsername(), db.getUsername());
    }

    /**
     * 更新：按明文更新后密文同步刷新
     */
    @Test
    void updateById_shouldRefreshCipherText() {
        Account user = insertUser("zhangsan@gmail.com");
        String oldCipherText = rawEmail(user.getId());

        String newEmail = "lisi@163.com";
        Account update = new Account();
        update.setId(user.getId());
        update.setEmail(newEmail);
        assertEquals(1, userMapper.updateById(update));

        assertNotEquals(oldCipherText, rawEmail(user.getId()), "密文应随更新刷新");
        assertEquals(newEmail, userMapper.selectById(user.getId()).getEmail());
        assertEquals(newEmail, update.getEmail(), "写入后实体应保留明文");
    }

    /**
     * 查询：直接用明文做等值检索（条件值自动加密后比对密文）
     */
    @Test
    void select_shouldQueryByPlainEmail() {
        Account user = insertUser("zhangsan@gmail.com");
        String email = user.getEmail();

        List<Account> hit = userMapper.selectList(new QueryWrapper<Account>()
                .eq("username", user.getUsername())
                .eq("email", email));
        assertEquals(1, hit.size());
        assertEquals(user.getId(), hit.getFirst().getId());

        List<Account> miss = userMapper.selectList(new QueryWrapper<Account>()
                .eq("username", user.getUsername())
                .eq("email", "zzz_not_exist@gmail.com"));
        assertTrue(miss.isEmpty());
    }

    /**
     * 更新：邮箱清空时保持空值
     */
    @Test
    void updateById_shouldKeepEmptyEmail() {
        Account user = insertUser("zhangsan@gmail.com");

        Account update = new Account();
        update.setId(user.getId());
        update.setEmail("");
        assertEquals(1, userMapper.updateById(update));

        assertEquals("", userMapper.selectById(user.getId()).getEmail());
    }

    /**
     * 删除：物理删除后查不到
     */
    @Test
    void deleteById_shouldRemoveRow() {
        Account user = insertUser("zhangsan@gmail.com");

        assertEquals(1, userMapper.deleteById(user.getId()));
        assertNull(userMapper.selectById(user.getId()));
        createdIds.remove(user.getId());
    }

    /**
     * 绕过实体映射直接取库里的值，用于断言落库为密文
     */
    private String rawEmail(Long id) {
        List<Map<String, Object>> rows = userMapper.selectMaps(new QueryWrapper<Account>()
                .select("email")
                .eq("id", id));
        assertFalse(rows.isEmpty());
        Object value = rows.getFirst().get("email");
        return value == null ? null : String.valueOf(value);
    }

    private Account insertUser(String email) {
        Account user = newUser(email);
        userMapper.insert(user);
        createdIds.add(user.getId());
        return user;
    }

    private static Account newUser(String email) {
        Account user = new Account();
        user.setUsername("test_" + UUID.randomUUID().toString().substring(0, 8));
        user.setEmail(email);
        user.setPersonId(1L);
        user.setCreatorId(0L);
        user.setCreator("AccountMapperTest");
        return user;
    }
}
