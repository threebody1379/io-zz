package io.zz.iam.permission.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 账户角色表
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@TableName(value = "iam_account_role", autoResultMap = true)
public class AccountRole extends InsertTenantEntity {
    /**
     * 账号ID
     */
    private Long accountId;

    /**
     * 角色ID
     */
    private Long roleId;
}
