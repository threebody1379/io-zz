package io.zz.infra.seqno.service;

import io.zz.infra.seqno.entity.SeqnoLog;
import io.zz.infra.seqno.entity.SeqnoScene;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 注意：implementationName 指定唯一实现类名，避免与其它模块的 MapStruct 实现类冲突。
 */
@Mapper(componentModel = "spring", implementationName = "SeqnoBeanConverterImpl")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而 getter 按 JavaBeans 规则推断属性名大小写可能不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    SeqnoSceneService.SeqnoSceneDTO fromScene(SeqnoScene scene);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SeqnoLogService.SeqnoLogDTO fromLog(SeqnoLog log);
}
