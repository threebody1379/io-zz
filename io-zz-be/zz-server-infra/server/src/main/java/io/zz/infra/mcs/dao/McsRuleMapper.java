package io.zz.infra.mcs.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.mcs.entity.McsRule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface McsRuleMapper extends BaseMapper<McsRule> {
}
