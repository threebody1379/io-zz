package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.Message;
import org.apache.ibatis.annotations.Mapper;

/**
 * SNS 消息明细单表 CRUD（append-only），复用 BaseMapper，不写 XML。
 * 本表无 tenant_id，所有查询必须先经父会话确认归属。
 */
@Mapper
public interface MessageMapper extends BaseMapper<Message> {
}
