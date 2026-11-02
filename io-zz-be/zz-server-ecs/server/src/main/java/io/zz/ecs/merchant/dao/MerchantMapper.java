package io.zz.ecs.merchant.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.merchant.entity.Merchant;
import org.apache.ibatis.annotations.Mapper;

/**
 * 商户 / 门店单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface MerchantMapper extends BaseMapper<Merchant> {
}
