package io.zz.uc.sso.login;

import io.zz.uc.account.RefType;

/**
 * 按账号关联类型（refType）加载领域数据的 loader。
 * <p>账号加载只负责凭据，领域主体（当前主数据人员，后续会员等）由对应实现装配。
 * 新增领域只需实现本接口并声明 refType，注册为 Spring Bean 后由 LoadRefDomainPipeline 自动路由。
 */
public interface LoadDomainProvider<T extends LoginParam> {

    RefType refType();

    void load(LoginPipeline.LoginContext<T> context);
}
