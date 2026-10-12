package io.zz.infra.dict.service;

import io.zz.infra.dict.entity.Dict;
import io.zz.infra.dict.entity.DictValue;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 注意：必须通过 implementationName 指定唯一的实现类名。
 * MapStruct(componentModel = "spring") 生成的实现类默认叫 DictBeanConverterImpl，
 * 各模块实现类名必须唯一，避免 Spring bean 名冲突。
 */
@Mapper(componentModel = "spring", implementationName = "DictBeanConverterImpl")
public interface DictBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射，
     * 部分字段属性名与 builder 方法名大小写不匹配时会被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    DictService.DictDTO fromDict(Dict dict);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    DictValueService.DictValueDTO fromDictValue(DictValue dictValue);

    /**
     * 树节点：children 由 TreeUtils 递归绑定，这里不做映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    DictValueService.DictValueTreeNodeDTO dictValueToTree(DictValue dictValue);
}
