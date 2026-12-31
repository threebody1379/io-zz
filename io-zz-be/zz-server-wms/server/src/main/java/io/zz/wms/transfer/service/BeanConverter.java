package io.zz.wms.transfer.service;

import io.zz.wms.transfer.domain.TransferOrder;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** transfer 包唯一转换器：禁用 builder，避免 SuperBuilder 属性静默丢值。 */
@Mapper(componentModel = "spring", implementationName = "WmsTransferBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TransferService.TransferOrderDTO fromTransferOrder(TransferOrder entity);
}
