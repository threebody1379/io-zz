package io.zz.mdm.org.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.org.domain.OrgPost;
import org.apache.ibatis.annotations.Mapper;

/** 组织-岗位关联 Mapper（md_org_post）。 */
@Mapper
public interface OrgPostMapper extends BaseMapper<OrgPost> {
}
