package io.zz.sns.external.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 小红书账号配置（个人号 / 企业号共用）：只放非敏感站点与渠道参数。
 * cookie 是高频变化的登录态，放 AccountToken，不在此处。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class XhsAccountConfig implements IAccountConfig {

    /** 站点 / 区域标识 */
    private String site;

    /** 渠道标识 */
    private String channel;
}
