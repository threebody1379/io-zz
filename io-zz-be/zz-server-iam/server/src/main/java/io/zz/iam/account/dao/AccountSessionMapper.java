package io.zz.iam.account.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.iam.account.entity.AccountSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * 账号会话Mapper
 */
@Mapper
public interface AccountSessionMapper extends BaseMapper<AccountSession> {
}
