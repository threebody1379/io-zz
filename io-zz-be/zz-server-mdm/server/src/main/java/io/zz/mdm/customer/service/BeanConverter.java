package io.zz.mdm.customer.service;

import io.zz.mdm.customer.domain.Customer;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 客户域唯一 BeanConverter：所有 Entity → DTO 映射集中在此。
 * 注意：implementationName 必须唯一，否则与其它域的 BeanConverterImpl 冲突。
 */
@Mapper(componentModel = "spring", implementationName = "CustomerBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CustomerService.CustomerDTO fromCustomer(Customer customer);

}
