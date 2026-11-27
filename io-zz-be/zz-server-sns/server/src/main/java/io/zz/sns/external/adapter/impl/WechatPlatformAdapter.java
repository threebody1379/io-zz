package io.zz.sns.external.adapter.impl;

import io.zz.sns.external.adapter.PlatformAdapter;
import io.zz.sns.external.entity.Account;
import io.zz.support.common.exception.ResultCode;
import org.springframework.stereotype.Component;

/**
 * 微信平台适配器骨架。
 * <p>
 * 接入点：appId / appSecret 取 {@link Account}，运行时 token 取 AccountToken；
 * token：GET https://api.weixin.qq.com/cgi-bin/token（公众号 / 服务号应用级 token）；
 * 粉丝：GET https://api.weixin.qq.com/cgi-bin/user/get 拉 openid 列表，
 * 再按 /cgi-bin/user/info 补 nickname / avatarUrl / unionId；
 * 小程序按 accountType 走 code2session 换取 openid，粉丝口径与公众号不同。
 * <p>
 * 框架阶段方法只抛「待接入」业务异常，不发起真实请求、不落库。
 */
@Component
public class WechatPlatformAdapter implements PlatformAdapter {

    @Override
    public Account.Platform platform() {
        return Account.Platform.WECHAT;
    }

    @Override
    public boolean supported() {
        return false;
    }

    @Override
    public TokenDTO fetchToken(Account account) {
        throw ResultCode.RUNTIME_EXCEPTION.toException("微信 token 获取待接入");
    }

    @Override
    public FanPageDTO fetchFans(Account account, FanQuery query) {
        throw ResultCode.RUNTIME_EXCEPTION.toException("微信粉丝拉取待接入");
    }
}
