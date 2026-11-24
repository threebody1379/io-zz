package io.zz.wms.quality.service;

import io.zz.wms.quality.domain.QualityTask;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** quality 包唯一转换器：禁用 builder，避免 SuperBuilder 属性静默丢值。 */
@Mapper(componentModel = "spring", implementationName = "WmsQualityBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    QualityTaskService.QualityTaskDTO fromQualityTask(QualityTask entity);
}
