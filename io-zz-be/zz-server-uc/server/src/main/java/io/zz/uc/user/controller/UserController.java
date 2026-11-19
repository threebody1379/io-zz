package io.zz.uc.user.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.google.common.base.Strings;
import io.zz.infra.captcha.api.CaptchaApi;
import io.zz.infra.shorturl.ShortUrlApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.web.context.ZzClient;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzUser;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.uc.app.service.AppService;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.entity.UserProfile;
import io.zz.uc.user.service.UserRegisterService;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.register.UserRegisterProcessor;
import io.zz.uc.user.service.register.param.UsernamePasswordParam;
import lombok.*;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 用户Controller
 */
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserRegisterService userRegisterService;
    private final AppService appService;
    private final ConfigClient configClient;
    private final CaptchaApi captchaApi;
    private final ShortUrlApi shortUrlApi;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("genders", Arrays.stream(GenderEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<UserService.UserDTO> page(@RequestBody UserService.PageReq req) {
        return userService.page(req);
    }

    @PostMapping("/list")
    public List<UserService.UserDTO> list(@RequestBody UserService.ListReq req) {
        return userService.list(req);
    }

    @PostMapping("/detail")
    public UserService.UserDTO detail(@RequestBody UserService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedPlain(true);
        return userService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public UserService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return userService.upsert(req.toReq(operator, resolveAppId(req)));
    }

    /**
     * 所属应用解析：跨服务调用只持有 appCode（如 ecs-server 按当前应用开通登录账号），
     * 这里统一转成 appId；都为空时交由 UserService 校验报错。
     */
    private Long resolveAppId(UpsertReq req) {
        if (req.getAppId() != null || StringUtils.isBlank(req.getAppCode())) {
            return req.getAppId();
        }
        return Optional.ofNullable(appService.getByCode(req.getAppCode()))
                .map(AppService.AppDTO::getId)
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("应用不存在: " + req.getAppCode()));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody UserService.StatReq req) {
        return userService.stat(req);
    }

    /**
     * 注册邀请
     */
    @PostMapping("/register/invitation")
    public InvitationResp invitation(@RequestBody InvitationReq req, WebOperator operator) {
        ZzUser zzUser = ZzContext.getUserOrThrow();
        String captchaRuleCode = configClient.getConfig(UsernamePasswordParam.INVITATION_CAPTCHA_RULE_CODE, String.class);
        Zssert.checkStringNotEmpty(captchaRuleCode, "邀请验证码规则不能为空");

        String code = RandomStringUtils.secure().nextNumeric(8);
        CaptchaApi.SendResp sendResp = captchaApi.send(CaptchaApi.SendReq.builder()
                .ruleCode(captchaRuleCode)
                .recipient(code)
                .code(code)
                .params(Map.of("appCode", zzUser.getAppCode()))
                .bizType("USER-REGISTER")
                .operator(operator)
                .build());

        String shortUrlCode = configClient.getConfig("uc.user.register.invitation.short-url.rule.code", String.class);
        Optional<ShortUrlApi.GetResp> getResp = Optional.empty();
        if (!Strings.isNullOrEmpty(shortUrlCode)) {
            getResp = Optional.ofNullable(shortUrlApi.get(ShortUrlApi.GetReq.builder()
                    .ruleCode(shortUrlCode)
                    .path(String.format("/register?invitationCode=%s", code))
                    .build()));
        }

        return InvitationResp.builder()
                .invitationCode(code)
                .expireTime(sendResp.getExpireTime())
                .shortUrl(getResp.map(ShortUrlApi.GetResp::getShortUrl).orElse(StringUtils.EMPTY))
                .shortUrlExpireTime(getResp.map(ShortUrlApi.GetResp::getCloseTime).orElse(null))
                .build();
    }

    @IgnoreAuth
    @PostMapping("/register")
    public void register(@RequestBody Map<String, Object> req, ZzClient zzClient) {
        UserRegisterProcessor.ProcessResult process = userRegisterService.process(req, zzClient);
        Zssert.isTrue(process.isSuccess(), process.getMsg());
    }

    @Data
    static class InvitationReq {

    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class InvitationResp {
        String invitationCode;
        LocalDateTime expireTime;
        String shortUrl;
        LocalDateTime shortUrlExpireTime;
    }

    @Data
    static class UpsertReq {
        Long id;
        String username;
        String password;
        String nickName;
        GenderEnum gender;
        String avatar;
        String email;
        String phone;
        Long appId;
        /**
         * 所属应用编码，跨服务调用时替代 appId（见 {@link #resolveAppId}）
         */
        String appCode;
        Long orgId;
        Set<String> postCodes;
        EnableEnum status;
        List<Long> roleIds;
        Map<UserProfile.ProfileType, UserProfile> profiles;
        boolean resetPassword;

        public UserService.UpsertReq toReq(WebOperator operator, Long resolvedAppId) {
            return UserService.UpsertReq.builder()
                    .user(User.builder()
                            .id(id)
                            .username(username)
                            .password(password)
                            .nickName(nickName)
                            .gender(gender)
                            .avatar(avatar)
                            .email(email)
                            .phone(phone)
                            .appId(resolvedAppId)
                            .orgId(orgId)
                            .postCodes(postCodes)
                            .status(status)
                            .build())
                    .roleIds(roleIds)
                    .profiles(profiles)
                    .resetPassword(resetPassword)
                    .operator(operator)
                    .build();
        }
    }
}
