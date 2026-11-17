package io.zz.ticket.ticket.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ticket.ticket.entity.TicketCategory;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工单分类 Mapper。单表 CRUD 走 BaseMapper，不写 XML。
 */
@Mapper
public interface TicketCategoryMapper extends BaseMapper<TicketCategory> {
}
