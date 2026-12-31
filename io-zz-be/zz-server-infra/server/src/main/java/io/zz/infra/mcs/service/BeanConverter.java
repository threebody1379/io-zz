package io.zz.infra.mcs.service;

import io.zz.infra.mcs.entity.Announce;
import io.zz.infra.mcs.entity.McsMsg;
import io.zz.infra.mcs.entity.McsMsgLog;
import io.zz.infra.mcs.entity.McsRule;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 注意：implementationName 指定唯一实现类名，避免与其它模块的 MapStruct 实现类冲突。
 */
@Mapper(componentModel = "spring", implementationName = "McsBeanConverterImpl")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * AnnounceDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而 sValue 的 getter getSValue() 按 JavaBeans 规则推断属性名为 "SValue"，与 builder 方法 sValue(...)
     * 大小写不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    AnnounceService.AnnounceDTO fromAnnounce(Announce announce);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    McsRuleService.McsRuleDTO fromMcsRule(McsRule mcsRule);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    McsMsgService.McsMsgDTO fromMcsMsg(McsMsg mcsMsg);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    McsMsgLogService.McsMsgLogDTO fromMcsMsgLog(McsMsgLog mcsMsgLog);
}
