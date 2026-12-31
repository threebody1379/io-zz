package io.zz.mdm.store.service;

import io.zz.mdm.store.domain.Store;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 店铺域唯一 BeanConverter：所有 Entity → DTO 映射集中在此。
 * 注意：implementationName 必须唯一，否则与其它域的 BeanConverterImpl 冲突。
 */
@Mapper(componentModel = "spring", implementationName = "StoreBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    StoreService.StoreDTO fromStore(Store store);

}
