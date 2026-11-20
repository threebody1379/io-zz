package io.zz.ecs.member.core.service;

import io.zz.ecs.member.core.entity.Member;
import io.zz.ecs.member.core.entity.MemberAddress;
import io.zz.ecs.member.core.entity.MemberInvoiceTitle;
import io.zz.ecs.member.core.entity.MemberLog;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 会员核心域统一的对象转换器（会员 / 收货地址 / 发票抬头共用）。
 * <p>
 * 注意：implementationName 指定唯一实现类名，避免与同应用内其它 {@code BeanConverter} 的
 * MapStruct 实现类（Spring bean 名）冲突。
 */
@Mapper(componentModel = "spring", implementationName = "MemberCoreBeanConverterImpl")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 部分字段 getter 大小写推断与 builder 方法不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    /**
     * user 为 iam 侧数据，实体转换时无来源，由 Service 在 needUser 场景单独回填。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    @Mapping(target = "user", ignore = true)
    MemberService.MemberDTO fromMember(Member member);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberAddressService.MemberAddressDTO fromMemberAddress(MemberAddress address);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberInvoiceTitleService.MemberInvoiceTitleDTO fromMemberInvoiceTitle(MemberInvoiceTitle invoiceTitle);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MemberLogService.MemberLogDTO fromMemberLog(MemberLog log);
}
