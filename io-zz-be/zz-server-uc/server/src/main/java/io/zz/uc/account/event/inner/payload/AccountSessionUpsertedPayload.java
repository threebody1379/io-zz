package io.zz.uc.account.event.inner.payload;

import io.zz.uc.account.service.AccountSessionService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 账号会话变更事件（如强制退出踢下线）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccountSessionUpsertedPayload implements Serializable {
    private AccountSessionService.AccountSessionDTO newValue;
    private AccountSessionService.AccountSessionDTO oldValue;
}
