package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.AccountToken;
import org.apache.ibatis.annotations.Mapper;

/**
 * 账号运行时令牌单表 CRUD：1:1 子表，无 tenant_id，以 account_id 隔离。
 */
@Mapper
public interface AccountTokenMapper extends BaseMapper<AccountToken> {
}
