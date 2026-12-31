package io.zz.mdm.customer.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.customer.domain.Customer;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CustomerMapper extends BaseMapper<Customer> {
}
