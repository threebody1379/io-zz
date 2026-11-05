package io.zz.ecs.member.core.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.member.core.entity.MemberLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 会员领域日志：append-only，只插入与查询，不提供更新 / 删除入口。
 * 写入统一走 MemberLogService#record，避免各处直接操作 Mapper 导致操作人与摘要口径不一致。
 */
@Mapper
public interface MemberLogMapper extends BaseMapper<MemberLog> {
}
