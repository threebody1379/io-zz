package io.zz.ticket.ticket.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ticket.ticket.entity.TicketSlaConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * SLA 配置 Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface TicketSlaConfigMapper extends BaseMapper<TicketSlaConfig> {
}
