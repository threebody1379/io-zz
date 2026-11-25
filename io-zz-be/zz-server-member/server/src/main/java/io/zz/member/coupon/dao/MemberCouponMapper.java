package io.zz.member.coupon.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.member.coupon.entity.MemberCoupon;
import org.apache.ibatis.annotations.Mapper;

/**
 * 会员优惠券单表 CRUD，直接继承 BaseMapper，不写 XML。
 */
@Mapper
public interface MemberCouponMapper extends BaseMapper<MemberCoupon> {
}
