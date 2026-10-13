package io.zz.flow.template.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.flow.template.entity.Form;
import org.apache.ibatis.annotations.Mapper;

/**
 * 流程表单定义 Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface FormMapper extends BaseMapper<Form> {
}
