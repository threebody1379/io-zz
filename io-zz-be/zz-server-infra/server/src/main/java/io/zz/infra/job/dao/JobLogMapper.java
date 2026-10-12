package io.zz.infra.job.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.job.entity.JobLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 任务日志表（job_log）Mapper。单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface JobLogMapper extends BaseMapper<JobLog> {
}
