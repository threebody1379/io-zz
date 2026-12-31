package io.zz.wms.transfer.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.transfer.domain.TransferItem;
import org.apache.ibatis.annotations.Mapper;

/** 子表无 tenant_id：以本表为入口的查询必须先经父表 TransferOrder 确认归属。 */
@Mapper
public interface TransferItemMapper extends BaseMapper<TransferItem> {
}
