package io.zz.iam.sso.login.pipelines;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.VersionUtils;
import io.zz.iam.app.dao.AppItemMapper;
import io.zz.iam.app.entity.AppItem;
import io.zz.iam.app.service.AppService;
import io.zz.iam.IamResultCode;
import io.zz.iam.sso.login.LoginPipeline;
import io.zz.iam.sso.login.LoginParam;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 校验登录应用是否存在且启用
 */
@Component
@RequiredArgsConstructor
public class LoadAppPipeline implements LoginPipeline {

    private final AppService appService;
    private final AppItemMapper appItemMapper;

    @Override
    public void login(LoginContext context) {
        AppService.AppDTO app = appService.getByCode(context.getParam().getAppCode());
        Zssert.checkNonNull(app, IamResultCode.APP_NOT_FOUND);
        Zssert.check(EnableEnum.ENABLE.equals(app.getStatus()), IamResultCode.APP_DISABLED);
        Zssert.check(app.getAllowLoginTypes().contains(context.getParam().getLoginType()), IamResultCode.LOGIN_TYPE_FORBIDDEN);
        checkVersionSupported(app, context.getParam());
        context.setApp(app);
    }

    /**
     * 当登录参数携带 os 与 version 时，直接按 appId+os 实时查询对应平台发布项，校验其 minSupportedVersion
     * 不高于客户端版本，低于最低可用版本则拒绝登录（强制升级）。发布项实时查询、不进缓存。
     */
    private void checkVersionSupported(AppService.AppDTO app, LoginParam param) {
        if (param.getOs() == null || StringUtils.isBlank(param.getVersion())) {
            return;
        }
        AppItem item = appItemMapper.selectOne(Wrappers.<AppItem>lambdaQuery()
                .eq(AppItem::getAppId, app.getId())
                .eq(AppItem::getOs, param.getOs()));
        if (item == null || StringUtils.isBlank(item.getMinSupportedVersion())) {
            return;
        }
        Zssert.check(VersionUtils.compareVersion(item.getMinSupportedVersion(), param.getVersion()) <= 0,
                IamResultCode.APP_VERSION_TOO_LOW);
    }
}
