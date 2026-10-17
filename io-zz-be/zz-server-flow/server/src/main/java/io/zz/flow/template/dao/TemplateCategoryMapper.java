package io.zz.flow.template.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.flow.template.entity.TemplateCategory;
import org.apache.ibatis.annotations.Mapper;

/**
 * 流程分类（树形）Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface TemplateCategoryMapper extends BaseMapper<TemplateCategory> {
}
