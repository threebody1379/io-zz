package io.zz.uc.org.event.inner.payload;

import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.uc.org.service.OrgService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Optional;

/**
 * 组织变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgUpsertedPayload implements Serializable {
    private OrgService.OrgDTO newValue;
    private OrgService.OrgDTO oldValue;

    private WebOperator operator;

    public Boolean isStatusTransitedTo(EnableEnum targetStatus) {
        return newValue.getStatus() != Optional.ofNullable(oldValue).map(OrgService.OrgDTO::getStatus).orElse(null)
                && newValue.getStatus() == targetStatus;
    }
}
