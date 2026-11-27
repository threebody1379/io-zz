package io.zz.sns.external.event.inner.payload;

import io.zz.sns.external.service.AccountService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 账号变更事件体；newValue / oldValue 内的 appSecret 已打码，不携带明文凭证。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccountUpsertedPayload implements Serializable {
    private AccountService.AccountDTO newValue;
    private AccountService.AccountDTO oldValue;
}
