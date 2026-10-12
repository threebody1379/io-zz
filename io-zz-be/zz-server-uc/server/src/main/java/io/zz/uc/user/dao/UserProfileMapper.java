package io.zz.uc.user.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.uc.user.entity.UserProfile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户Mapper
 */
@Mapper
public interface UserProfileMapper extends BaseMapper<UserProfile> {
}
