package io.zz.ticket.ticket.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ticket.ticket.entity.TicketCommunication;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface TicketCommunicationMapper extends BaseMapper<TicketCommunication> {
}
