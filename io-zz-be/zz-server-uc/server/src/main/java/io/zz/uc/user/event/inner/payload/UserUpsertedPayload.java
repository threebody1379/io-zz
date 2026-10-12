package io.zz.uc.user.event.inner.payload;

import io.zz.uc.user.service.UserService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 用户变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserUpsertedPayload implements Serializable {
    private UserService.UserDTO newValue;
    private UserService.UserDTO oldValue;
}
