package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.Conversation;
import org.apache.ibatis.annotations.Mapper;

/**
 * SNS 私信会话单表 CRUD，复用 BaseMapper，不写 XML。
 * 会话带 tenant_id，查询自动走租户隔离；消息子表无 tenant_id，须经会话确认归属。
 */
@Mapper
public interface ConversationMapper extends BaseMapper<Conversation> {
}
