package io.zz.infra.mcs.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.mcs.entity.AnnounceViewLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 * 批量能力（MyBatis-Plus 3.5.17）：insert(Collection) / updateById(Collection) / insertOrUpdate(Collection)，
 * 返回 List<BatchResult>，不是影响行数。
 */
@Mapper
public interface AnnounceViewLogMapper extends BaseMapper<AnnounceViewLog> {
}
