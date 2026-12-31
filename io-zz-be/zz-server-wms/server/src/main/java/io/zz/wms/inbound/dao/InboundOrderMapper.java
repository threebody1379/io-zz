package io.zz.wms.inbound.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.inbound.domain.InboundOrder;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface InboundOrderMapper extends BaseMapper<InboundOrder> {
}
