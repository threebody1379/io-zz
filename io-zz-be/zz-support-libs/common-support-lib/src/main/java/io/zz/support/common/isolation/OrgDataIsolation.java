package io.zz.support.common.isolation;

import io.zz.support.common.enums.DataScopeEnum;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Set;

/**
 * 完整的隔离上下文 账户+租户+org
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class OrgDataIsolation extends TenantDataIsolation{
    private Long accountId;
    private DataScopeEnum dataScope;
    private Long orgId;
    private Set<Long> allowOrgIds;
}
