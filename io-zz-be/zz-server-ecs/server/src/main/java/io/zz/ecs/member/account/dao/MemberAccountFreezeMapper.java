package io.zz.ecs.member.account.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.member.account.entity.MemberAccountFreeze;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface MemberAccountFreezeMapper extends BaseMapper<MemberAccountFreeze> {
}
