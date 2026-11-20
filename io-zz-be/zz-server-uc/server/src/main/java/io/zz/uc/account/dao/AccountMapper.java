package io.zz.uc.account.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.uc.account.entity.Account;
import org.apache.ibatis.annotations.Mapper;

/**
 * 账号Mapper
 */
@Mapper
public interface AccountMapper extends BaseMapper<Account> {
}
