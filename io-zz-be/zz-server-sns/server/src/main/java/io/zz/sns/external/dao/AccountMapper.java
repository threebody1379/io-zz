package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.Account;
import org.apache.ibatis.annotations.Mapper;

/**
 * SNS 账号单表 CRUD，直接复用 BaseMapper，不写 XML。
 */
@Mapper
public interface AccountMapper extends BaseMapper<Account> {
}
