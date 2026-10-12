package io.zz.infra.shorturl.service;

import io.zz.infra.shorturl.entity.ShortUrl;
import io.zz.infra.shorturl.entity.ShortUrlRule;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 注意：implementationName 指定唯一实现类名，避免与其它模块的 MapStruct 实现类冲突。
 */
@Mapper(componentModel = "spring", implementationName = "ShortUrlBeanConverterImpl")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 属性名（首字母小写、第二字母大写）与 builder 方法名大小写不匹配时会被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    ShortUrlService.ShortUrlDTO fromShortUrl(ShortUrl shortUrl);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ShortUrlRuleService.ShortUrlRuleDTO fromShortUrlRule(ShortUrlRule shortUrlRule);
}
