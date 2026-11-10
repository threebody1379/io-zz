package io.zz.report.def.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.report.def.entity.ReportCategory;
import org.apache.ibatis.annotations.Mapper;

/**
 * 报表分类（树形）Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface ReportCategoryMapper extends BaseMapper<ReportCategory> {
}
