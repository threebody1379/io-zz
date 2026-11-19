package io.zz.mdm.person.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.person.domain.PersonOrg;
import org.apache.ibatis.annotations.Mapper;

/** 人员-组织关联 Mapper（md_person_org）。 */
@Mapper
public interface PersonOrgMapper extends BaseMapper<PersonOrg> {
}
