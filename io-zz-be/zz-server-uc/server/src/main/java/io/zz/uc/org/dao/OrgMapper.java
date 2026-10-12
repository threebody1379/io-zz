package io.zz.uc.org.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.uc.org.entity.Org;
import org.apache.ibatis.annotations.Mapper;

/**
 * 组织部门Mapper
 */
@Mapper
public interface OrgMapper extends BaseMapper<Org> {
}
