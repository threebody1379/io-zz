package io.zz.mdm.material.event.inner.payload;

import io.zz.mdm.material.service.BrandService;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 品牌变更事件载荷。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrandUpsertedPayload implements Serializable {
    private BrandService.BrandDTO newValue;
    private BrandService.BrandDTO oldValue;
    private WebOperator operator;
}
