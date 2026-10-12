package io.zz.uc.user.service;

import io.zz.support.common.web.context.ZzClient;
import io.zz.uc.user.service.register.UserRegisterProcessor;

import java.util.Map;

/**
 * 用于维护用户资料
 */
public interface UserRegisterService {

    UserRegisterProcessor.ProcessResult process(Map<String, Object> params, ZzClient zzClient);

}
