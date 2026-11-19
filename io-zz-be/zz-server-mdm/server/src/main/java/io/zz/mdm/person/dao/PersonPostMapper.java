package io.zz.mdm.person.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.person.domain.PersonPost;
import org.apache.ibatis.annotations.Mapper;

/** 人员-岗位关联 Mapper（md_person_post）。 */
@Mapper
public interface PersonPostMapper extends BaseMapper<PersonPost> {
}
