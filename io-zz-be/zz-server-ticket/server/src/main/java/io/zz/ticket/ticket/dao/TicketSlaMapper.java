package io.zz.ticket.ticket.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ticket.ticket.entity.TicketSla;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 * 工单档案按 ticket_id 单条查询，定时扫描按 level + deadline 批量筛选。
 */
@Mapper
public interface TicketSlaMapper extends BaseMapper<TicketSla> {
}
