package io.zz.ecs.member.benefit.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface MemberBenefitRuleMapper extends BaseMapper<MemberBenefitRule> {
}
