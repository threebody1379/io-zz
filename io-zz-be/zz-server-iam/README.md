# 用户服务

用户服务, 包含用户登录, 角色, 菜单, 登录日志

## 已完成清单

1. 菜单管理(树形结构)
2. 角色管理(树形结构)
3. 应用管理(编码全局唯一, 一个用户/手机号在一个应用下唯一)
4. 组织架构统一由主数据 md_org 维护
5. 角色分配菜单与数据权限
6. 用户分配角色
7. 登录日志
8. 用户协议（协议版本、强制签署、是否要求登录、适用应用、适用场景）与用户签署记录

## 相关系统参数

1. iam.account.profile.email.change.captcha.rule
    * 如果需要"更新邮箱"验证, 需要在系统参数中配置对应的"邮件验证码规则"
2. iam.account.profile.phone.change.captcha.rule
    * 如果需要"更新手机号"验证, 需要在系统参数中配置对应的"手机验证码规则"
3. iam.account.welcome.mcs.rule
    * 如果需要给新用户"发一条欢迎消息", 需要配置"消息推送规则"
4. iam.sso.login.phone.captcha.rule
    * 如果需要开启"手机号登录", 需要在系统参数中配置对应的"手机验证码规则"
5. iam.sso.login.email.captcha.rule
    * 如果需要开启"邮箱登录", 需要在系统参数中配置对应的"邮件验证码规则"
6. iam.account.login.welcome.mcs.rule
    * 如果需要给登录用户"发一条欢迎消息", 需要配置"消息推送规则"
