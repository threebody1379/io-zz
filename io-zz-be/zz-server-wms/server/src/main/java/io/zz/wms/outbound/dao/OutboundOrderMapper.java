package io.zz.wms.outbound.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.outbound.domain.OutboundOrder;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OutboundOrderMapper extends BaseMapper<OutboundOrder> {
}
