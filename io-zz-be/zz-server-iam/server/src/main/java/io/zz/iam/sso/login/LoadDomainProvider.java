package io.zz.iam.sso.login;

import io.zz.support.common.enums.DomainType;

/**
 * 按账号领域类型（{@link DomainType}）加载领域数据的 loader。
 * <p>账号加载只负责凭据，领域主体（当前企业内部员工，后续会员等）由对应实现装配。
 * 新增领域只需实现本接口并声明 domainType，注册为 Spring Bean 后由 LoadRefDomainPipeline 自动路由。
 */
public interface LoadDomainProvider<T extends LoginParam> {

    DomainType domainType();

    void load(LoginPipeline.LoginContext<T> context);
}
