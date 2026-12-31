package io.zz.ecs.tms.service;

import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.entity.ExpressOrder;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 运输管理域对象转换器。
 * <p>
 * implementationName 指定唯一实现类名，避免与同应用内其它 {@code BeanConverter}
 * 的 MapStruct 实现类（Spring bean 名）冲突。
 */
@Mapper(componentModel = "spring", implementationName = "TmsBeanConverterImpl")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder()，
     * 部分字段 getter 推断与 builder 方法大小写不匹配，会静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    LogisticsSupplierService.LogisticsSupplierDTO fromLogisticsSupplier(LogisticsSupplier supplier);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ExpressOrderService.ExpressOrderDTO fromExpressOrder(ExpressOrder expressOrder);
}
