package io.zz.wms.outbound.service;

import io.zz.wms.outbound.domain.OutboundOrder;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** outbound 包唯一转换器：禁用 builder，避免 SuperBuilder 属性静默丢值。 */
@Mapper(componentModel = "spring", implementationName = "WmsOutboundBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OutboundService.OutboundOrderDTO fromOutboundOrder(OutboundOrder entity);
}
