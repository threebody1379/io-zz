package io.zz.wms.outbound.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.outbound.domain.CheckTask;
import org.apache.ibatis.annotations.Mapper;

/** 复核任务以出库单为归属入口，任务级查询必须校验 outboundOrderId。 */
@Mapper
public interface CheckTaskMapper extends BaseMapper<CheckTask> {
}
