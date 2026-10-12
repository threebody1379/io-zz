package io.zz.support.common.isolation;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 只有tenant, 用于事件等
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class TenantDataIsolation {
    private Long tenantId;
}
