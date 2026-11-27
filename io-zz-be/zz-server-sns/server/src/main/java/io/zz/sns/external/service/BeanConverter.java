package io.zz.sns.external.service;

import io.zz.sns.external.entity.Account;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BeanConverter {

    /**
     * 必须禁用 builder：DTO 带 @SuperBuilder 时 MapStruct 默认走 builder，
     * 首字母小写、第二个字母大写的属性（如 appId）可能被静默跳过。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    AccountService.AccountDTO fromAccount(Account account);
}
