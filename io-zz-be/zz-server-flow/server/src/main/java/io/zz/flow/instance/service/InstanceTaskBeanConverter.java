package io.zz.flow.instance.service;

import io.zz.flow.instance.entity.InstanceTask;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 必须禁用 builder 模式（原因同 {@link InstanceBeanConverter}）。
 */
@Mapper(componentModel = "spring")
public interface InstanceTaskBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    InstanceTaskService.InstanceTaskDTO fromInstanceTask(InstanceTask task);
}
