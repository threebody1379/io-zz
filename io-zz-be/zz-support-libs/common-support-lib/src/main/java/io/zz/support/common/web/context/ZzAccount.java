package io.zz.support.common.web.context;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.utils.TokenUtils;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import javax.crypto.SecretKey;
import java.util.Set;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class ZzAccount {
    private static final String BEARER_PREFIX = "Bearer ";

    private Long sessionId;

    private TokenType tokenType;

    private Long accountId;

    @JsonProperty("username")
    private String accountName;

    private DomainType domainType;

    private String nickName;

    private String appCode;

    private Long tenantId;

    private DataScopeEnum dataScope;

    private Long orgId;

    private String orgName;

    //部门太多的话 考虑压缩
    private Set<Long> allowOrgIds;

    @Getter
    @AllArgsConstructor
    public enum TokenType {
        ACCESS("access"),
        REFRESH("refresh");
        private final String desc;
    }

    public WebOperator toOperator() {
        return WebOperator.builder()
                .tenantId(tenantId)
                .operatorId(accountId)
                .operatorName(accountName)
                .operatorOrgId(orgId)
                .operatorOrgName(orgName)
                .build();
    }

    public static ZzAccount ofJwtAuthorization(String authorization, SecretKey secretKey) {
        if (StringUtils.isBlank(authorization)) {
            return null;
        }
        String jwt = Strings.CS.removeStart(authorization, BEARER_PREFIX);
        if (StringUtils.isBlank(jwt)) {
            return null;
        }
        return TokenUtils.decode(jwt, secretKey);

    }
}
