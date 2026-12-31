package io.zz.mdm.org.event.inner.payload;

import io.zz.mdm.org.service.OrgService;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 组织变更事件载荷。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgUpsertedPayload implements Serializable {
    private OrgService.OrgDTO newValue;
    private OrgService.OrgDTO oldValue;
    private WebOperator operator;
}
