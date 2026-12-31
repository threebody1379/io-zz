package io.zz.wms.stocktake.service;

import io.zz.wms.stocktake.domain.StockCheck;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** stocktake 包唯一转换器：禁用 builder，避免 SuperBuilder 属性静默丢值。 */
@Mapper(componentModel = "spring", implementationName = "WmsStockCheckBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    StockCheckService.StockCheckDTO fromStockCheck(StockCheck entity);
}
