package io.zz.iam.permission.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.iam.permission.entity.Role;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色Mapper
 */
@Mapper
public interface RoleMapper extends BaseMapper<Role> {
}
