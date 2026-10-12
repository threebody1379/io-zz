package io.zz.agent.model.service;

import io.zz.agent.model.entity.Model;
import io.zz.agent.model.entity.ModelVendor;
import io.zz.agent.model.entity.ModelCredential;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * model 域 Bean 转换器。
 */
@Mapper(componentModel = "spring", implementationName = "ModelBeanConverterImpl")
public interface ModelBeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认走 builder 会因
     * getter 推断的属性名与 builder 方法名大小写不匹配而静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    ModelCredentialService.ModelCredentialDTO fromModelCredential(ModelCredential credential);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ModelService.ModelDTO fromModel(Model model);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ModelVendorService.VendorDTO fromVendor(ModelVendor vendor);
}
