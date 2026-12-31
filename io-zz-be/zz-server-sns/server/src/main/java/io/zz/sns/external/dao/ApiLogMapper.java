package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.ApiLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * SNS 第三方调用日志单表 CRUD：append-only，只走 insert / select，不写 XML。
 */
@Mapper
public interface ApiLogMapper extends BaseMapper<ApiLog> {
}
