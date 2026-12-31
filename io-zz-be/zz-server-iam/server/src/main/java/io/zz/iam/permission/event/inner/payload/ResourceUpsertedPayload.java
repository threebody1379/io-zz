package io.zz.iam.permission.event.inner.payload;

import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.iam.permission.service.ResourceService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Optional;

/**
 * 资源变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResourceUpsertedPayload implements Serializable {
    private ResourceService.ResourceDTO newValue;
    private ResourceService.ResourceDTO oldValue;

    private WebOperator operator;

    public Boolean isStatusTransitedTo(EnableEnum targetStatus) {
        return newValue.getStatus() != Optional.ofNullable(oldValue).map(ResourceService.ResourceDTO::getStatus).orElse(null)
                && newValue.getStatus() == targetStatus;
    }
}
