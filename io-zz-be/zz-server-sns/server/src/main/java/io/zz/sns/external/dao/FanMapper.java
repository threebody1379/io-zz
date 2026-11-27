package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.Fan;
import org.apache.ibatis.annotations.Mapper;

/**
 * SNS 粉丝档案单表 CRUD，直接复用 BaseMapper，不写 XML。
 */
@Mapper
public interface FanMapper extends BaseMapper<Fan> {
}
