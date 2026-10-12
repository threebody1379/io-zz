package io.zz.uc.user.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.uc.user.entity.UserSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户会话Mapper
 */
@Mapper
public interface UserSessionMapper extends BaseMapper<UserSession> {
}
