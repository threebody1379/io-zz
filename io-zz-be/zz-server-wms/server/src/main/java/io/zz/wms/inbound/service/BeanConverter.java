package io.zz.wms.inbound.service;

import io.zz.wms.inbound.domain.InboundOrder;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** inbound 包唯一转换器：禁用 builder，避免 SuperBuilder 属性静默丢值。 */
@Mapper(componentModel = "spring", implementationName = "WmsInboundBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    InboundService.InboundOrderDTO fromInboundOrder(InboundOrder entity);
}
