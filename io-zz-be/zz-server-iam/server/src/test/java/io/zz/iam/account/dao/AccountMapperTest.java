package io.zz.iam.account.dao;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.support.dao.mybatisplus.plugins.encrypt.IEncryptor;
import io.zz.iam.account.entity.Account;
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
    private AccountMapper accountMapper;

    @Autowired
    private IEncryptor encryptor;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        createdIds.forEach(accountMapper::deleteById);
        createdIds.clear();
    }

    /**
     * 新增：邮箱以密文落库，读取解密回明文，且内存中的实体不被密文污染
     */
    @Test
    void insert_shouldEncryptEmailAndDecryptOnRead() {
        String email = "zhangsan@gmail.com";
        Account account = newAccount(email);

        assertEquals(1, accountMapper.insert(account));
        assertNotNull(account.getId());
        assertEquals(email, account.getEmail(), "写入后实体应保留明文");

        String cipherText = rawEmail(account.getId());
        assertNotEquals(email, cipherText, "邮箱不应以明文落库");
        assertEquals(email, encryptor.decrypt(cipherText));

        Account db = accountMapper.selectById(account.getId());
        assertNotNull(db);
        assertEquals(email, db.getEmail());
        assertEquals(account.getAccountName(), db.getAccountName());
    }

    /**
     * 更新：按明文更新后密文同步刷新
     */
    @Test
    void updateById_shouldRefreshCipherText() {
        Account account = insertAccount("zhangsan@gmail.com");
        String oldCipherText = rawEmail(account.getId());

        String newEmail = "lisi@163.com";
        Account update = new Account();
        update.setId(account.getId());
        update.setEmail(newEmail);
        assertEquals(1, accountMapper.updateById(update));

        assertNotEquals(oldCipherText, rawEmail(account.getId()), "密文应随更新刷新");
        assertEquals(newEmail, accountMapper.selectById(account.getId()).getEmail());
        assertEquals(newEmail, update.getEmail(), "写入后实体应保留明文");
    }

    /**
     * 查询：直接用明文做等值检索（条件值自动加密后比对密文）
     */
    @Test
    void select_shouldQueryByPlainEmail() {
        Account account = insertAccount("zhangsan@gmail.com");
        String email = account.getEmail();

        List<Account> hit = accountMapper.selectList(new QueryWrapper<Account>()
                .eq("account_name", account.getAccountName())
                .eq("email", email));
        assertEquals(1, hit.size());
        assertEquals(account.getId(), hit.getFirst().getId());

        List<Account> miss = accountMapper.selectList(new QueryWrapper<Account>()
                .eq("account_name", account.getAccountName())
                .eq("email", "zzz_not_exist@gmail.com"));
        assertTrue(miss.isEmpty());
    }

    /**
     * 更新：邮箱清空时保持空值
     */
    @Test
    void updateById_shouldKeepEmptyEmail() {
        Account account = insertAccount("zhangsan@gmail.com");

        Account update = new Account();
        update.setId(account.getId());
        update.setEmail("");
        assertEquals(1, accountMapper.updateById(update));

        assertEquals("", accountMapper.selectById(account.getId()).getEmail());
    }

    /**
     * 删除：物理删除后查不到
     */
    @Test
    void deleteById_shouldRemoveRow() {
        Account account = insertAccount("zhangsan@gmail.com");

        assertEquals(1, accountMapper.deleteById(account.getId()));
        assertNull(accountMapper.selectById(account.getId()));
        createdIds.remove(account.getId());
    }

    /**
     * 绕过实体映射直接取库里的值，用于断言落库为密文
     */
    private String rawEmail(Long id) {
        List<Map<String, Object>> rows = accountMapper.selectMaps(new QueryWrapper<Account>()
                .select("email")
                .eq("id", id));
        assertFalse(rows.isEmpty());
        Object value = rows.getFirst().get("email");
        return value == null ? null : String.valueOf(value);
    }

    private Account insertAccount(String email) {
        Account account = newAccount(email);
        accountMapper.insert(account);
        createdIds.add(account.getId());
        return account;
    }

    private static Account newAccount(String email) {
        Account account = new Account();
        account.setAccountName("test_" + UUID.randomUUID().toString().substring(0, 8));
        account.setEmail(email);
        account.setDomainType(io.zz.support.common.enums.DomainType.EMPLOYEE);
        account.setDomainId(1L);
        account.setCreatorId(0L);
        account.setCreator("AccountMapperTest");
        return account;
    }
}
