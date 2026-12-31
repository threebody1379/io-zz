package io.zz.iam.tenant.event.inner.payload;

import io.zz.iam.tenant.service.TenantService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 租户变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantUpsertedPayload implements Serializable {
    private TenantService.TenantDTO newValue;
    private TenantService.TenantDTO oldValue;
}
