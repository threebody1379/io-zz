package io.zz.ecs.member.service;

import io.zz.ecs.member.entity.Member;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface MemberBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * MemberDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而部分字段 getter 大小写推断与 builder 方法不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberService.MemberDTO fromMember(Member member);
}
