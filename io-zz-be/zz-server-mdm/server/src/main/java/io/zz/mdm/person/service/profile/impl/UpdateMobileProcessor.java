package io.zz.mdm.person.service.profile.impl;

import io.zz.mdm.person.domain.Person;
import io.zz.mdm.person.service.PersonService;
import io.zz.mdm.person.service.profile.PersonProfileProcessor;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.RegexUtils;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 修改人员手机号（管理端维护，ENSURE 只校验格式，不发送验证码）。 */
@Component
@RequiredArgsConstructor
public class UpdateMobileProcessor implements PersonProfileProcessor {
    private final PersonService personService;

    @Override
    public ProcessResult ensure(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        if (StringUtils.isNotBlank(param.getMobile())) {
            Zssert.checkStringMatch(param.getMobile().trim(), RegexUtils.MOBILE_PATTERN, "手机号格式错误");
        }
        return PersonProfileProcessor.super.ensure(context);
    }

    @Override
    public ProcessResult process(ProfileContext context) {
        ensure(context);
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        List<String> nullFields = new ArrayList<>();
        if (context.has("mobile") && StringUtils.isBlank(param.getMobile())) {
            nullFields.add("mobile");
        }

        personService.upsert(PersonService.UpsertReq.builder()
                .person(Person.builder()
                        .id(context.getPerson().getId())
                        .mobile(StringUtils.isBlank(param.getMobile()) ? null : param.getMobile().trim())
                        .build())
                .updateNullFields(nullFields)
                .operator(context.getOperator())
                .build());
        return null;
    }

    @Data
    private static class Param {
        private String mobile;
    }
}
