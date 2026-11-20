package io.zz.support.web.context;

import com.google.common.base.Strings;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.isolation.OrgDataIsolation;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.ZzHeaders;
import io.zz.support.common.web.context.ZzEmployee;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Optional;

/**
 * 数据隔离
 */
@Slf4j
public class DataIsolationContextInterceptor implements HandlerInterceptor {


    public DataIsolationContextInterceptor() {
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        ZzAccount account = ZzContext.getAccount();
        if (account != null) {
            OrgDataIsolation.OrgDataIsolationBuilder<?, ?> builder = OrgDataIsolation.builder()
                    .accountId(account.getAccountId())
                    .tenantId(account.getTenantId())
                    .dataScope(DataScopeEnum.SELF);
            if (account.getDomainType() == DomainType.EMPLOYEE) {
                ZzEmployee employee = (ZzEmployee) JsonUtil.convert(account.getDomainData(), DomainType.EMPLOYEE.getDataType());
                if (employee != null) {
                    builder.dataScope(Optional.ofNullable(employee.getDataScope()).orElse(DataScopeEnum.SELF))
                            .orgId(employee.getOrgId())
                            .allowOrgIds(employee.getAllowOrgIds());
                }
            }
            OrgDataIsolation meta = builder.build();

            DataIsolationContext.init(meta);
            return true;
        }

        String isolationHeader = request.getHeader(ZzHeaders.ZZ_DATA_ISOLATION.getHeader());
        if (!Strings.isNullOrEmpty(isolationHeader)) {
            OrgDataIsolation isolationMeta = ZzHeaders.ZZ_DATA_ISOLATION.decode(isolationHeader);
            DataIsolationContext.init(isolationMeta);
            return true;
        }

        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                @Nullable Exception ex) {
        DataIsolationContext.clear();
    }

}
