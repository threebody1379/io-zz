package io.zz.mdm.contract.service;

import io.zz.mdm.contract.domain.Contract;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 合同域唯一 BeanConverter：所有 Entity → DTO 映射集中在此。
 * 注意：implementationName 必须唯一，否则与其它域的 BeanConverterImpl 冲突。
 */
@Mapper(componentModel = "spring", implementationName = "ContractBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ContractService.ContractDTO fromContract(Contract contract);

}
