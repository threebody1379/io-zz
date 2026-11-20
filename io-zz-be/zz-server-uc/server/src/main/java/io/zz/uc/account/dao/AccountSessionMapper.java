package io.zz.uc.account.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.uc.account.entity.AccountSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * 账号会话Mapper
 */
@Mapper
public interface AccountSessionMapper extends BaseMapper<AccountSession> {
}
