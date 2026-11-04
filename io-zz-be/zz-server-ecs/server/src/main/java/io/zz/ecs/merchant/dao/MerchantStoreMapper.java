package io.zz.ecs.merchant.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.merchant.entity.MerchantStore;
import org.apache.ibatis.annotations.Mapper;

/**
 * 门店档案 Mapper：单表 CRUD 全部走 BaseMapper，不写 XML。
 */
@Mapper
public interface MerchantStoreMapper extends BaseMapper<MerchantStore> {
}
