package io.zz.ecs.member.benefit.service;

import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 会员权益域统一的对象转换器（权益规则 / 会员权益共用）。
 * <p>
 * 注意：implementationName 指定唯一实现类名，避免与同应用内其它 {@code BeanConverter} 的
 * MapStruct 实现类（Spring bean 名）冲突。
 */
@Mapper(componentModel = "spring", implementationName = "MemberBenefitBeanConverterImpl")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 部分字段 getter 大小写推断与 builder 方法不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberBenefitRuleService.MemberBenefitRuleDTO fromMemberBenefitRule(MemberBenefitRule rule);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberBenefitService.MemberBenefitDTO fromMemberBenefit(MemberBenefit benefit);
}
