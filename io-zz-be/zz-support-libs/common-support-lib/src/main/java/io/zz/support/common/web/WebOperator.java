package io.zz.support.common.web;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.Objects;

@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class WebOperator {
    public final static WebOperator SYS = WebOperator.builder()
            .tenantId(0L)
            .operatorId(0L)
            .operatorName("系统")
            .operatorOrgId(0L)
            .operatorOrgName("系统")
            .build();
    public final static WebOperator EMPTY = WebOperator.builder().build();
    private Long tenantId;
    private Long operatorId;
    private String operatorName;
    private Long operatorOrgId;
    private String operatorOrgName;

    public static WebOperator from(Map<String, Object> json) {
        if (json == null) {
            return null;
        }
        return WebOperator.builder()
                .tenantId((Long) json.get("tenantId"))
                .operatorOrgId((Long) json.get("operatorOrgId"))
                .operatorOrgName((String) json.get("operatorOrgName"))
                .operatorId((Long) json.get("operatorId"))
                .operatorName((String) json.get("operatorName"))
                .build();
    }

    public static WebOperator from(JsonNode json) {
        if (json == null) {
            return null;
        }
        return WebOperator.builder()
                .tenantId(json.get("tenantId").asLong())
                .operatorOrgId(json.get("operatorOrgId").asLong())
                .operatorOrgName(json.get("operatorOrgName").asString())
                .operatorId(json.get("operatorId").asLong())
                .operatorName(json.get("operatorName").asString())
                .build();
    }

    public boolean isSys() {
        return Objects.equals(operatorOrgId, SYS.getOperatorOrgId());
    }
}
