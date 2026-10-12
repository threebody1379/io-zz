package io.zz.agent.rag.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface KnowledgeDataSourceMapper extends BaseMapper<KnowledgeDataSource> {
}
