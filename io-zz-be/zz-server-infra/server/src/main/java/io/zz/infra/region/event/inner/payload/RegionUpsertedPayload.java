package io.zz.infra.region.event.inner.payload;

import io.zz.infra.region.service.RegionService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Optional;

/**
 * 行政区划变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegionUpsertedPayload implements Serializable {
    private RegionService.RegionDTO newValue;
    private RegionService.RegionDTO oldValue;

    private WebOperator operator;

    public Boolean isStatusTransitedTo(EnableEnum targetStatus) {
        return newValue.getStatus() != Optional.ofNullable(oldValue).map(RegionService.RegionDTO::getStatus).orElse(null)
                && newValue.getStatus() == targetStatus;
    }
}
