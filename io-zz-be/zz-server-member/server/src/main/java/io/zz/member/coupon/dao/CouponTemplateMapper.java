package io.zz.member.coupon.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.member.coupon.entity.CouponTemplate;
import org.apache.ibatis.annotations.Mapper;

/**
 * 优惠券模板单表 CRUD，直接继承 BaseMapper，不写 XML。
 */
@Mapper
public interface CouponTemplateMapper extends BaseMapper<CouponTemplate> {
}
