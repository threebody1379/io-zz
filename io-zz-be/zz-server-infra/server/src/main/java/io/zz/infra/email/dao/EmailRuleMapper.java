package io.zz.infra.email.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.email.entity.EmailRule;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EmailRuleMapper extends BaseMapper<EmailRule> {
}
