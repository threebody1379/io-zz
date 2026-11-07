package io.zz.ecs.wms.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.wms.entity.Inventory;
import org.apache.ibatis.annotations.Mapper;

/**
 * 库存台账 Mapper：仅基础 CRUD。
 * 数量变更统一走 {@code InventoryService.process -> applyQty}，由 MyBatis-Plus 的
 * {@code lambdaUpdate().setSql(...)} 完成原子更新，不在此处堆砌条件 UPDATE 方法
 * （参考 member.account 的 MemberAccountMapper）。
 */
@Mapper
public interface InventoryMapper extends BaseMapper<Inventory> {
}
