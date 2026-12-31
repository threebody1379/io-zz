package io.zz.iam.permission.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.iam.permission.entity.AccountRole;
import org.apache.ibatis.annotations.Mapper;

/**
 * 账户角色Mapper
 */
@Mapper
public interface AccountRoleMapper extends BaseMapper<AccountRole> {
}
