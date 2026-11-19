package io.zz.mdm.foundation.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.foundation.entity.Contact;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ContactMapper extends BaseMapper<Contact> {
}
