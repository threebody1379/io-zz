package io.zz.ticket.ticket.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ticket.ticket.entity.TicketType;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工单类型 Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface TicketTypeMapper extends BaseMapper<TicketType> {
}
