package io.zz.uc.user.event.inner.payload;

import io.zz.uc.user.service.UserSessionService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 用户会话变更事件（如强制退出踢下线）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessionUpsertedPayload implements Serializable {
    private UserSessionService.UserSessionDTO newValue;
    private UserSessionService.UserSessionDTO oldValue;
}
