package io.zz.mdm.org.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.org.domain.Org;
import org.apache.ibatis.annotations.Mapper;

/** 组织主数据 Mapper（md_org）。 */
@Mapper
public interface OrgMapper extends BaseMapper<Org> {
}
