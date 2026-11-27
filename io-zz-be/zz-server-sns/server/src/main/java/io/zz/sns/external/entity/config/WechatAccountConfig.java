package io.zz.sns.external.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 微信账号配置（小程序 / 服务号 / 公众号共用）：
 * 只放非敏感开发参数，appSecret 在 Account 主表，token 在 AccountToken。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WechatAccountConfig implements IAccountConfig {

    /** 小程序场景值 / 微信场景参数 */
    private String scene;

    /** 开放平台第三方平台 appId（非密钥） */
    private String componentAppId;

    /** OAuth 授权回调地址 */
    private String redirectUri;

    /** 事件回调验签 token（非密钥，需与公众平台服务器配置一致） */
    private String callbackToken;
}
