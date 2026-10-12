package io.zz.infra.oplog.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.oplog.entity.Oplog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 操作日志表（oplog）Mapper。单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface OplogMapper extends BaseMapper<Oplog> {
}
