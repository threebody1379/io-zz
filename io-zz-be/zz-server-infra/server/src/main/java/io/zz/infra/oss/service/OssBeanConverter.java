package io.zz.infra.oss.service;

import io.zz.infra.oss.entity.OssFile;
import io.zz.infra.oss.entity.OssProvider;
import io.zz.infra.oss.entity.OssProviderBucket;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 注意：必须通过 implementationName 指定唯一的实现类名。
 * MapStruct(componentModel = "spring") 生成的实现类默认叫 OssBeanConverterImpl，
 * 各模块实现类名必须唯一，避免 Spring bean 名冲突。
 */
@Mapper(componentModel = "spring", implementationName = "OssBeanConverterImpl")
public interface OssBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * XxxDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射，
     * 部分字段属性名与 builder 方法名大小写不匹配时会被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    OssProviderService.OssProviderDTO fromOssProvider(OssProvider provider);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OssProviderBucketService.OssProviderBucketDTO fromOssProviderBucket(OssProviderBucket bucket);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OssFileService.OssFileDTO fromOssFile(OssFile file);
}
