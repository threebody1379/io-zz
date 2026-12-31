package io.zz.wms.transfer.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.transfer.domain.TransferOrder;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TransferOrderMapper extends BaseMapper<TransferOrder> {
}
