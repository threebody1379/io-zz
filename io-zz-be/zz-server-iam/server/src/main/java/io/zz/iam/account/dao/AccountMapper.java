package io.zz.iam.account.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.iam.account.entity.Account;
import org.apache.ibatis.annotations.Mapper;

/**
 * 账号Mapper
 */
@Mapper
public interface AccountMapper extends BaseMapper<Account> {
}
