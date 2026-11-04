package io.zz.ecs.merchant.service;

import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.entity.MerchantStore;
import io.zz.ecs.merchant.service.MerchantService;
import io.zz.ecs.merchant.service.MerchantStoreService;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 商户域对象转换器。
 * <p>
 * implementationName 指定唯一实现类名，避免与同应用内其它 {@code BeanConverter}
 * 的 MapStruct 实现类（Spring bean 名）冲突。
 */
@Mapper(componentModel = "spring", implementationName = "MerchantBeanConverterImpl")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder()，
     * 部分字段 getter 推断与 builder 方法大小写不匹配，会静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    MerchantService.MerchantDTO fromMerchant(Merchant merchant);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MerchantStoreService.MerchantStoreDTO fromMerchantStore(MerchantStore store);
}
