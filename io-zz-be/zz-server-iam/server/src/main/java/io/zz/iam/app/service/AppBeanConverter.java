package io.zz.iam.app.service;

import io.zz.iam.app.entity.App;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * app域 Bean转换器
 */
@Mapper(componentModel = "spring", implementationName = "AppBeanConverterImpl")
public interface AppBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AppService.AppDTO fromApp(App app);
}
