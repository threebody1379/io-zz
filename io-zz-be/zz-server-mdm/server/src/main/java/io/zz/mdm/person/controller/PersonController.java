package io.zz.mdm.person.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.person.domain.Person;
import io.zz.mdm.person.domain.Person.IdTypeEnum;
import io.zz.mdm.person.service.PersonProfileService;
import io.zz.mdm.person.service.PersonService;
import io.zz.mdm.person.service.profile.PersonProfileProcessor.Action;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 人员主档接口；服务内路径 /person/**，网关前缀 /mdm/**。
 * 维护人员基本信息（可多组织、多岗位），iam 账号通过 person_id 关联。
 */
@RestController
@RequestMapping("/person")
@RequiredArgsConstructor
public class PersonController {
    private final PersonService personService;
    private final PersonProfileService personProfileService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "genders", Arrays.stream(GenderEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "idTypes", Arrays.stream(IdTypeEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<PersonService.PersonDTO> page(@RequestBody PersonService.PageReq req) {
        return personService.page(req);
    }

    @PostMapping("/list")
    public List<PersonService.PersonDTO> list(@RequestBody PersonService.ListReq req) {
        return personService.list(req);
    }

    @PostMapping("/detail")
    public PersonService.PersonDTO detail(@RequestBody PersonService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return personService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public PersonService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return personService.upsert(req.toReq(operator));
    }

    /** 人员资料更新预校验（格式 / 组织岗位可用性），不落库 */
    @PostMapping("/profile/update/ensure")
    public PersonProfileService.ProcessResult profileEnsure(@RequestBody @Validated Map<String, Object> req,
                                                            WebOperator operator) {
        return personProfileService.process(toProfileParam(req,
                PersonProfileService.ProcessorParam.ProcessMode.ENSURE, operator));
    }

    /** 按动作更新人员资料（可一次提交多个 action/actions） */
    @PostMapping("/profile/update")
    public PersonProfileService.ProcessResult profileUpdate(@RequestBody @Validated Map<String, Object> req,
                                                            WebOperator operator) {
        return personProfileService.process(toProfileParam(req,
                PersonProfileService.ProcessorParam.ProcessMode.PROCESS, operator));
    }

    private static final String SCENE = "人员资料更新";

    /** 与 iam /mine/profile/update 一致：id / action(s) 与业务字段平铺在同一请求体中 */
    private PersonProfileService.ProcessorParam toProfileParam(Map<String, Object> req,
                                                               PersonProfileService.ProcessorParam.ProcessMode mode,
                                                               WebOperator operator) {
        Zssert.checkNonNull(req, ResultCode.INVALID_PARAMS, "请求参数不能为空");
        Zssert.check(!req.isEmpty(), ResultCode.INVALID_PARAMS, "请求参数不能为空");
        Long id = Optional.ofNullable(req.get("id"))
                .map(e -> Long.valueOf(e.toString()))
                .orElse(null);
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "人员ID不能为空");
        Stream<Action> single = Optional.ofNullable(req.get("action"))
                .map(e -> Stream.of(parseAction(e.toString())))
                .orElse(Stream.empty());
        Stream<Action> multiple = Optional.ofNullable(req.get("actions"))
                .map(e -> JsonUtil.toObjectList(JsonUtil.toJsonString(e), Action.class).stream())
                .orElse(Stream.empty());
        List<Action> actions = Stream.concat(single, multiple)
                .sorted(Comparator.comparing(Action::getPriority))
                .toList();
        Zssert.checkNotEmpty(actions, ResultCode.INVALID_PARAMS, "操作不能为空");
        return PersonProfileService.ProcessorParam.builder()
                .mode(mode)
                .actions(actions)
                .id(id)
                .params(req)
                .scene(SCENE)
                .operator(operator)
                .build();
    }

    private Action parseAction(String value) {
        try {
            return Action.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw ResultCode.INVALID_PARAMS.toException("未知的人员资料更新操作[{}]", value);
        }
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        GenderEnum gender;
        LocalDate birthday;
        String mobile;
        String email;
        IdTypeEnum idType;
        String idNo;
        /** 所属组织 ID：null 不改，空数组清空，有值全量覆盖 */
        List<Long> orgIds;
        /** 岗位 ID：null 不改，空数组清空，有值全量覆盖 */
        List<Long> postIds;
        String remark;
        EnableEnum status;
        /** 需要显式置空的实体属性名，如 ["birthday", "remark"]；组织 / 岗位清空用空数组 */
        List<String> updateNullFields;

        public PersonService.UpsertReq toReq(WebOperator operator) {
            return PersonService.UpsertReq.builder()
                    .person(Person.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .gender(gender)
                            .birthday(birthday)
                            .mobile(mobile)
                            .email(email)
                            .idType(idType)
                            .idNo(idNo)
                            .remark(remark)
                            .status(status)
                            .build())
                    .orgIds(orgIds)
                    .postIds(postIds)
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
