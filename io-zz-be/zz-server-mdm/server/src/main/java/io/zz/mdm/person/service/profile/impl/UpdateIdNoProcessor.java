package io.zz.mdm.person.service.profile.impl;

import io.zz.mdm.person.domain.Person;
import io.zz.mdm.person.domain.Person.IdTypeEnum;
import io.zz.mdm.person.service.PersonService;
import io.zz.mdm.person.service.profile.PersonProfileProcessor;
import io.zz.support.common.json.JsonUtil;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 修改人员证件信息：证件类型 + 证件号码（证件号码可清空）。 */
@Component
@RequiredArgsConstructor
public class UpdateIdNoProcessor implements PersonProfileProcessor {
    private final PersonService personService;

    @Override
    public ProcessResult process(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        List<String> nullFields = new ArrayList<>();
        if (context.has("idNo") && StringUtils.isBlank(param.getIdNo())) {
            nullFields.add("idNo");
        }

        personService.upsert(PersonService.UpsertReq.builder()
                .person(Person.builder()
                        .id(context.getPerson().getId())
                        .idType(param.getIdType())
                        .idNo(StringUtils.isBlank(param.getIdNo()) ? null : param.getIdNo().trim())
                        .build())
                .updateNullFields(nullFields)
                .operator(context.getOperator())
                .build());
        return null;
    }

    @Data
    private static class Param {
        private IdTypeEnum idType;
        private String idNo;
    }
}
