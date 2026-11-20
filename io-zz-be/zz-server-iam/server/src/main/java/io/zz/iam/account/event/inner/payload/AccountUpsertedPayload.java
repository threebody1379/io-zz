package io.zz.iam.account.event.inner.payload;

import io.zz.iam.account.service.AccountService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 账号变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccountUpsertedPayload implements Serializable {
    private AccountService.AccountDTO newValue;
    private AccountService.AccountDTO oldValue;
}
