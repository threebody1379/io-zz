package io.zz.mdm.person.service.profile.impl;

import io.zz.mdm.person.domain.Person;
import io.zz.mdm.person.service.PersonService;
import io.zz.mdm.person.service.profile.PersonProfileProcessor;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 修改人员基本资料：姓名 / 性别 / 出生日期 / 备注。 */
@Component
@RequiredArgsConstructor
public class UpdateBasicProcessor implements PersonProfileProcessor {
    private final PersonService personService;

    @Override
    public ProcessResult ensure(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        if (context.has("name")) {
            Zssert.checkStringNotEmpty(param.getName(), "人员姓名不能为空");
        }
        if (param.getBirthday() != null) {
            Zssert.check(!param.getBirthday().isAfter(LocalDate.now()), ResultCode.INVALID_PARAMS,
                    "出生日期不能晚于今天");
        }
        if (param.getStatus() != null) {
            Zssert.check(param.getStatus() == EnableEnum.ENABLE || param.getStatus() == EnableEnum.DISABLE,
                    ResultCode.INVALID_PARAMS, "状态非法");
        }
        return PersonProfileProcessor.super.ensure(context);
    }

    @Override
    public ProcessResult process(ProfileContext context) {
        ensure(context);
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        List<String> nullFields = new ArrayList<>();
        if (context.has("birthday") && param.getBirthday() == null) {
            nullFields.add("birthday");
        }
        if (context.has("remark") && StringUtils.isBlank(param.getRemark())) {
            nullFields.add("remark");
        }

        personService.upsert(PersonService.UpsertReq.builder()
                .person(Person.builder()
                        .id(context.getPerson().getId())
                        .name(param.getName())
                        .gender(param.getGender())
                        .birthday(param.getBirthday())
                        .remark(StringUtils.isBlank(param.getRemark()) ? null : param.getRemark().trim())
                        .status(param.getStatus())
                        .build())
                .updateNullFields(nullFields)
                .operator(context.getOperator())
                .build());
        return null;
    }

    @Data
    private static class Param {
        private String name;
        private GenderEnum gender;
        private LocalDate birthday;
        private String remark;
        private EnableEnum status;
    }
}
