package io.zz.iam.account.service;

import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptFieldMasker;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.entity.AccountSession;
import io.zz.iam.account.service.AccountSessionService;
import org.mapstruct.AfterMapping;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.MappingTarget;

/**
 * account域 Bean转换器
 */
@Mapper(componentModel = "spring", implementationName = "AccountBeanConverterImpl")
public interface AccountBeanConverter {

    /**
     * 基础映射。<b>是否对 {@code @EncryptField} 字段按 {@code maskType} 打码由 {@code needPlain} 决定</b>：
     * {@code true}=保留明文（detail / upsert / 内部调用），其它=打码（list / page 对外输出）。
     * 该决策通过 MapStruct 的 {@link Context} 在 {@link #maskIfNeeded} 中完成，单一方法即可覆盖两种场景。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    AccountService.AccountDTO fromAccount(Account account, @Context Boolean needPlain);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AccountSessionService.AccountSessionDTO fromAccountSession(AccountSession session);

    @AfterMapping
    default void maskIfNeeded(@MappingTarget AccountService.AccountDTO dto, @Context Boolean needPlain) {
        if (!Boolean.TRUE.equals(needPlain)) {
            EncryptFieldMasker.mask(dto);
        }
    }
}
