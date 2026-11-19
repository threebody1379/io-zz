package io.zz.mdm.person.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.person.domain.Person;
import org.apache.ibatis.annotations.Mapper;

/** 人员主数据 Mapper（md_person）。 */
@Mapper
public interface PersonMapper extends BaseMapper<Person> {
}
