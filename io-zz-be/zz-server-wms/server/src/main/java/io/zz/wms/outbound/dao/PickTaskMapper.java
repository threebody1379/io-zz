package io.zz.wms.outbound.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.outbound.domain.PickTask;
import org.apache.ibatis.annotations.Mapper;

/** 拣货任务以出库单为归属入口，任务级查询必须校验 outboundOrderId。 */
@Mapper
public interface PickTaskMapper extends BaseMapper<PickTask> {
}
