package io.zz.support.common.web.context;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.json.JsonUtil;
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
import java.util.Map;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ZzAccount {
    private static final String BEARER_PREFIX = "Bearer ";

    @JsonProperty("sid")
    private Long sessionId;

    @JsonProperty("tt")
    private TokenType tokenType;

    @JsonProperty("aid")
    private Long accountId;

    @JsonProperty("an")
    private String accountName;

    /** 关联人员ID：domainType=EMPLOYEE 时为 md_person.id */
    @JsonProperty("did")
    private Long domainId;

    @JsonProperty("dt")
    private DomainType domainType;

    @JsonProperty("nn")
    private String nickName;

    @JsonProperty("ac")
    private String appCode;

    @JsonProperty("tid")
    private Long tenantId;

    /**
     * 领域数据：按当前 {@link #domainType} 的领域结构平铺存储。
     * 企业内部员工的 key 为 ds / oi / on / ai（见 {@link ZzEmployee}）；
     * 会员等其它领域结构不同，按需扩展对应的强类型对象。
     */
    @JsonProperty("dd")
    private Map<String, Object> domainData;

    @Getter
    @AllArgsConstructor
    public enum TokenType {
        ACCESS("access"),
        REFRESH("refresh");
        private final String desc;
    }

    public WebOperator toOperator() {
        WebOperator.WebOperatorBuilder<?, ?> builder = WebOperator.builder()
                .tenantId(tenantId)
                .operatorId(accountId)
                .operatorName(StringUtils.firstNonBlank(nickName, accountName));
        if (domainType == DomainType.EMPLOYEE && domainData != null) {
            ZzEmployee employee = (ZzEmployee) JsonUtil.convert(domainData, DomainType.EMPLOYEE.getDataType());
            if (employee != null) {
                builder.operatorOrgId(employee.getOrgId());
                builder.operatorOrgName(employee.getOrgName());
            }
        }
        return builder.build();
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
