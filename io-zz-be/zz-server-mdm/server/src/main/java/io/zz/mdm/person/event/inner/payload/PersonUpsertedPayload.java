package io.zz.mdm.person.event.inner.payload;

import io.zz.mdm.person.service.PersonService;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 人员变更事件载荷。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonUpsertedPayload implements Serializable {
    private PersonService.PersonDTO newValue;
    private PersonService.PersonDTO oldValue;
    private WebOperator operator;
}
