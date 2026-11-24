package io.zz.wms.core.service;

import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.domain.StockPolicy;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.domain.Zone;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** core 包唯一转换器：每个方法都禁用 builder，避免 SuperBuilder 属性静默丢值。 */
@Mapper(componentModel = "spring", implementationName = "WmsCoreBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    WarehouseService.WarehouseDTO fromWarehouse(Warehouse entity);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ZoneService.ZoneDTO fromZone(Zone entity);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    LocationService.LocationDTO fromLocation(Location entity);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    StockPolicyService.StockPolicyDTO fromStockPolicy(StockPolicy entity);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    LpnService.LpnDTO fromLpn(Lpn entity);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    StockFreezeService.StockFreezeDTO fromStockFreeze(StockFreeze entity);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    StockRecordService.StockRecordDTO fromStockRecord(StockRecord entity);
}
