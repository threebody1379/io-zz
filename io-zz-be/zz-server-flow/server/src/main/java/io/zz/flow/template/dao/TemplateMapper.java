package io.zz.flow.template.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.flow.template.entity.Template;
import org.apache.ibatis.annotations.Mapper;

/**
 * 审批流程定义（模板）Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface TemplateMapper extends BaseMapper<Template> {
}
