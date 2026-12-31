package io.zz.flow.instance.service;

import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceCc;
import io.zz.flow.instance.entity.InstanceTask;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * instance 域 Bean 转换器（实例、抄送、任务）。
 * <p>
 * 必须禁用 builder 模式。
 * <p>
 * XxxDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
 * 而字段的 getter 按 JavaBeans 规则推断属性名，与 builder 方法大小写不匹配时字段会被静默跳过。
 * 改用无参构造 + setter 后可正常映射。
 */
@Mapper(componentModel = "spring", implementationName = "InstanceBeanConverterImpl")
public interface InstanceBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    InstanceService.InstanceDTO fromInstance(Instance instance);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    InstanceCcService.InstanceCcDTO fromInstanceCc(InstanceCc instanceCc);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    InstanceTaskService.InstanceTaskDTO fromInstanceTask(InstanceTask task);
}
