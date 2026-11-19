package io.zz.mdm.person.service.impl;

import com.google.common.base.Strings;
import io.zz.mdm.person.service.PersonProfileService;
import io.zz.mdm.person.service.PersonService;
import io.zz.mdm.person.service.profile.PersonProfileProcessor;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PersonProfileServiceImpl implements PersonProfileService {
    private final PersonService personService;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ProcessResult process(ProcessorParam param) {
        Zssert.checkNonNull(param.getId(), ResultCode.INVALID_PARAMS, "人员ID不能为空");
        PersonService.PersonDTO person = personService.list(PersonService.ListReq.builder()
                        .id(param.getId())
                        .build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);

        List<Pair<PersonProfileProcessor.Action, PersonProfileProcessor.ProcessResult>> results = param.getActions().stream()
                .map(action -> {
                    PersonProfileProcessor bean = applicationContext.getBean(action.getProcessor());
                    PersonProfileProcessor.ProfileContext context = PersonProfileProcessor.ProfileContext.builder()
                            .person(person)
                            .action(action)
                            .params(param.getParams())
                            .scene(param.getScene())
                            .operator(param.getOperator())
                            .build();
                    PersonProfileProcessor.ProcessResult result = param.getMode() == ProcessorParam.ProcessMode.PROCESS
                            ? bean.process(context) : bean.ensure(context);
                    return Pair.of(action, Optional.ofNullable(result)
                            .orElse(PersonProfileProcessor.ProcessResult.success()));
                })
                .toList();

        return ProcessResult.builder()
                .success(results.stream().allMatch(p -> p.getValue().isSuccess()))
                .msg(results.stream()
                        .map(p -> p.getValue().getMsg())
                        .filter(msg -> !Strings.isNullOrEmpty(msg))
                        .findFirst().orElse(StringUtils.EMPTY))
                .results(results.stream().collect(Collectors.toMap(Pair::getKey, Pair::getValue)))
                .build();
    }
}
