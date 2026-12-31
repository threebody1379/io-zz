package io.zz.mdm.person.service.profile.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.mdm.org.dao.PostMapper;
import io.zz.mdm.org.domain.Post;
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

/** 修改人员岗位（多对多，全量覆盖；空数组清空）。 */
@Component
@RequiredArgsConstructor
public class UpdatePostProcessor implements PersonProfileProcessor {
    private final PersonService personService;
    private final PostMapper postMapper;

    @Override
    public ProcessResult ensure(ProfileContext context) {
        if (!context.has("postIds")) return PersonProfileProcessor.super.ensure(context);
        Set<Long> postIds = idsOf(parse(context));
        if (!postIds.isEmpty()) {
            long valid = postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                    .in(Post::getId, postIds).eq(Post::getStatus, EnableEnum.ENABLE));
            Zssert.check(valid == postIds.size(), ResultCode.INVALID_PARAMS, "岗位不存在或已禁用");
        }
        return PersonProfileProcessor.super.ensure(context);
    }

    @Override
    public ProcessResult process(ProfileContext context) {
        ensure(context);
        personService.upsert(PersonService.UpsertReq.builder()
                .person(Person.builder().id(context.getPerson().getId()).build())
                .postIds(parse(context).getPostIds())
                .operator(context.getOperator())
                .build());
        return null;
    }

    private Set<Long> idsOf(Param param) {
        return param.getPostIds() == null ? Set.of()
                : param.getPostIds().stream().filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private Param parse(ProfileContext context) {
        return JsonUtil.toObject(context.getParams(), Param.class);
    }

    @Data
    private static class Param {
        private List<Long> postIds;
    }
}
