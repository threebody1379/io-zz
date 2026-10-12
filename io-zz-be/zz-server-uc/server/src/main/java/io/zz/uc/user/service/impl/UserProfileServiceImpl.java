package io.zz.uc.user.service.impl;

import com.google.common.base.Strings;
import io.zz.uc.UcResultCode;
import io.zz.uc.user.service.UserProfileService;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.profile.UserProfileProcessor;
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
public class UserProfileServiceImpl implements UserProfileService {
    private final UserService userService;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional
    public ProcessResult process(ProcessorParam param) {
        UserService.UserDTO user = userService.list(UserService.ListReq.builder()
                        .id(param.getId())
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.USER_NOT_FOUND::toException);

        List<Pair<UserProfileProcessor.Action, UserProfileProcessor.ProcessResult>> results = param.getActions().stream()
                .map(e -> {
                    UserProfileProcessor bean = applicationContext.getBean(e.getProcessor());
                    UserProfileProcessor.ProfileContext context = UserProfileProcessor.ProfileContext.builder()
                            .user(user)
                            .action(e)
                            .params(param.getParams())
                            .scene(param.getScene())
                            .operator(param.getOperator())
                            .build();
                    UserProfileProcessor.ProcessResult process;
                    if (param.getMode() == ProcessorParam.ProcessMode.PROCESS) {
                        process = bean.process(context);
                    } else {
                        process = bean.ensure(context);
                    }
                    return Pair.of(e, Optional.ofNullable(process).orElse(UserProfileProcessor.ProcessResult.success()));
                })
                .toList();


        return ProcessResult.builder()
                .success(results.stream().allMatch(p -> p.getValue().isSuccess()))
                .msg(results.stream()
                        .map(e -> e.getValue().getMsg())
                        .filter(p -> !Strings.isNullOrEmpty(p))
                        .findFirst().orElse(StringUtils.EMPTY))
                .results(results.stream().collect(Collectors.toMap(Pair::getKey, Pair::getValue)))
                .build();
    }
}
