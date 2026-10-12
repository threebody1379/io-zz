package io.zz.uc.user.service.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzClient;
import io.zz.uc.app.service.AppService;
import io.zz.uc.user.service.UserRegisterService;
import io.zz.uc.user.service.register.RegisterParam;
import io.zz.uc.user.service.register.UserRegisterProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;
import tools.jackson.databind.JsonNode;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserRegisterServiceImpl implements UserRegisterService {
    private final AppService appService;
    private final ApplicationContext applicationContext;
    private final Validator validator;

    @Override
    public UserRegisterProcessor.ProcessResult process(Map<String, Object> param, ZzClient zzClient) {
        String jsonString = JsonUtil.toJsonString(param);
        JsonNode jsonNode = JsonUtil.readTree(jsonString);
        String appCode = jsonNode.path("appCode").asString();
        Zssert.checkStringNotEmpty(appCode, "应用编码不能为空");
        String action = jsonNode.path("action").asString();
        Zssert.checkStringNotEmpty(action, "注册方式不能为空");

        AppService.AppDTO app = appService.getByCode(appCode);
        DataIsolationContext.init(app.getTenantId());
        UserRegisterProcessor.Action actionEnum = UserRegisterProcessor.Action.valueOf(action);


        RegisterParam object = JsonUtil.toObject(jsonString, actionEnum.getParamClazz());

        Errors errors = validator.validateObject(object);
        if (errors.hasErrors()) {
            throw ResultCode.INVALID_PARAMS.toException(errors.getFieldError().getDefaultMessage());
        }

        object.setClient(zzClient);
        return applicationContext.getBean(actionEnum.getProcessor())
                .process(UserRegisterProcessor.RegisterContext.builder()
                        .action(actionEnum)
                        .app(app)
                        .params(object)
                        .scene("注册")
                        .build());
    }
}
