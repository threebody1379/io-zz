package io.zz.mdm.supplier.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.supplier.domain.Supplier;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SupplierMapper extends BaseMapper<Supplier> {
}
