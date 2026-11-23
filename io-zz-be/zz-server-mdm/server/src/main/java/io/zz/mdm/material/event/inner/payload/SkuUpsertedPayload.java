package io.zz.mdm.material.event.inner.payload;

import io.zz.mdm.material.service.SkuService;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** SKU 变更事件载荷。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SkuUpsertedPayload implements Serializable {
    private SkuService.SkuDTO newValue;
    private SkuService.SkuDTO oldValue;
    private WebOperator operator;
}
