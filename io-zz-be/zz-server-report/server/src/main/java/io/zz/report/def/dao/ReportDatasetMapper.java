package io.zz.report.def.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.report.def.entity.ReportDataset;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface ReportDatasetMapper extends BaseMapper<ReportDataset> {
}
