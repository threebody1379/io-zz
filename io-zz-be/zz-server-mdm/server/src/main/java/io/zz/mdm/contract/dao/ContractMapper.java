package io.zz.mdm.contract.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.mdm.contract.domain.Contract;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ContractMapper extends BaseMapper<Contract> {
}
