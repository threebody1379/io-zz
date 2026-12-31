package io.zz.mdm.org.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.org.domain.Post;
import org.apache.ibatis.annotations.Mapper;

/** 岗位主数据 Mapper（md_post）。 */
@Mapper
public interface PostMapper extends BaseMapper<Post> {
}
