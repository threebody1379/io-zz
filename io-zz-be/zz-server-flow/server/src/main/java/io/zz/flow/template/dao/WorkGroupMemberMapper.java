package io.zz.flow.template.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.flow.template.entity.WorkGroupMember;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作组成员 Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface WorkGroupMemberMapper extends BaseMapper<WorkGroupMember> {
}
