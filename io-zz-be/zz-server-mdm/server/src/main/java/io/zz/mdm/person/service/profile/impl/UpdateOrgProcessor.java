package io.zz.mdm.person.service.profile.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.mdm.org.dao.OrgMapper;
import io.zz.mdm.org.domain.Org;
import io.zz.mdm.person.domain.Person;
import io.zz.mdm.person.service.PersonService;
import io.zz.mdm.person.service.profile.PersonProfileProcessor;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 修改人员所属组织（多对多，全量覆盖；空数组清空）。 */
@Component
@RequiredArgsConstructor
public class UpdateOrgProcessor implements PersonProfileProcessor {
    private final PersonService personService;
    private final OrgMapper orgMapper;

    @Override
    public ProcessResult ensure(ProfileContext context) {
        if (!context.has("orgIds")) return PersonProfileProcessor.super.ensure(context);
        Set<Long> orgIds = idsOf(parse(context));
        if (!orgIds.isEmpty()) {
            long valid = orgMapper.selectCount(Wrappers.<Org>lambdaQuery()
                    .in(Org::getId, orgIds).eq(Org::getStatus, EnableEnum.ENABLE));
            Zssert.check(valid == orgIds.size(), ResultCode.INVALID_PARAMS, "组织不存在或已禁用");
        }
        return PersonProfileProcessor.super.ensure(context);
    }

    @Override
    public ProcessResult process(ProfileContext context) {
        ensure(context);
        personService.upsert(PersonService.UpsertReq.builder()
                .person(Person.builder().id(context.getPerson().getId()).build())
                .orgIds(parse(context).getOrgIds())
                .operator(context.getOperator())
                .build());
        return null;
    }

    private Set<Long> idsOf(Param param) {
        return param.getOrgIds() == null ? Set.of()
                : param.getOrgIds().stream().filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private Param parse(ProfileContext context) {
        return JsonUtil.toObject(context.getParams(), Param.class);
    }

    @Data
    private static class Param {
        private List<Long> orgIds;
    }
}
