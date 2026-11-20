package io.zz.iam.permission.event.inner.payload;

import io.zz.iam.permission.service.RoleService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 角色变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoleUpsertedPayload implements Serializable {
    private RoleService.RoleDTO newValue;
    private RoleService.RoleDTO oldValue;
}
