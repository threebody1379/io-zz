package io.zz.support.common.isolation;

import com.alibaba.ttl.TransmittableThreadLocal;

import java.util.Optional;

public class DataIsolationContext {
    private static final TransmittableThreadLocal<TenantDataIsolation> TENANT_THREAD_LOCAL = new TransmittableThreadLocal<>();
    private static final TransmittableThreadLocal<OrgDataIsolation> ORG_THREAD_LOCAL = new TransmittableThreadLocal<>();

    public static void init(OrgDataIsolation orgDataIsolation) {
        if (orgDataIsolation == null) {
            return;
        }
        if (orgDataIsolation.getTenantId() != null) {
            TENANT_THREAD_LOCAL.set(TenantDataIsolation.builder()
                    .tenantId(orgDataIsolation.getTenantId())
                    .build());
        }
        ORG_THREAD_LOCAL.set(orgDataIsolation);
    }

    public static void init(Long tenantId) {
        if (tenantId == null) {
            return;
        }
        TENANT_THREAD_LOCAL.set(TenantDataIsolation.builder()
                .tenantId(tenantId)
                .build());
        ORG_THREAD_LOCAL.set(OrgDataIsolation.builder()
                .tenantId(tenantId)
                .build());
    }

    public static void initIfAbsent(OrgDataIsolation orgDataIsolation) {
        if (orgDataIsolation != null && ORG_THREAD_LOCAL.get() == null) {
            ORG_THREAD_LOCAL.set(orgDataIsolation);
            TENANT_THREAD_LOCAL.set(TenantDataIsolation.builder()
                    .tenantId(orgDataIsolation.getTenantId())
                    .build());

        }
    }

    public static void initIfAbsent(Long tenantId) {
        if (tenantId != null && TENANT_THREAD_LOCAL.get() == null) {
            TENANT_THREAD_LOCAL.set(TenantDataIsolation.builder()
                    .tenantId(tenantId)
                    .build());

        }
    }

    public static OrgDataIsolation getOrg() {
        return ORG_THREAD_LOCAL.get();
    }

    public static Optional<OrgDataIsolation> getOrgOpt() {
        return Optional.ofNullable(ORG_THREAD_LOCAL.get());
    }

    public static TenantDataIsolation getTenant() {
        return TENANT_THREAD_LOCAL.get();
    }

    public static Optional<TenantDataIsolation> getTenantOpt() {
        return Optional.ofNullable(TENANT_THREAD_LOCAL.get());
    }

    public static void clear() {
        ORG_THREAD_LOCAL.remove();
        TENANT_THREAD_LOCAL.remove();
    }

}
