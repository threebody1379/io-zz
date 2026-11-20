package io.zz.uc.sso.login.pipelines.domain.loader;

import io.zz.mdm.org.MdmOrgApi;
import io.zz.mdm.person.PersonApi;
import io.zz.support.common.enums.DomainType;
import io.zz.uc.account.service.AccountService;
import io.zz.uc.sso.login.LoadDomainProvider;
import io.zz.uc.sso.login.LoginParam;
import io.zz.uc.sso.login.LoginPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.Collections;

/**
 * 主数据人员领域加载：按账号 refId 直接查询 PersonApi，补齐人员、组织与岗位。
 * <p>后续会员等领域新增对应 loader 即可，无需改动登录流水线。
 */
@Component
@RequiredArgsConstructor
public class MdmPersonDomainLoader implements LoadDomainProvider<LoginParam> {

    private final PersonApi personApi;

    @Override
    public DomainType domainType() {
        return DomainType.MDM_PERSON;
    }

    @Override
    public void load(LoginPipeline.LoginContext<LoginParam> context) {
        AccountService.AccountDTO account = context.getAccount();
        if (account.getRefId() == null) {
            return;
        }
        PersonApi.PersonVO person = personApi.list(PersonApi.ListReq.builder()
                        .ids(Collections.singleton(account.getRefId()))
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (person == null) {
            return;
        }
        account.setPerson(person);
        account.setNickName(person.getName());
        account.setGender(person.getGender());
        PersonApi.OrgVO firstOrg = CollectionUtils.isEmpty(person.getOrgs()) ? null : person.getOrgs().getFirst();
        account.setOrgId(firstOrg == null ? null : firstOrg.getId());
        if (firstOrg != null) {
            MdmOrgApi.OrgVO org = new MdmOrgApi.OrgVO();
            org.setId(firstOrg.getId());
            org.setCode(firstOrg.getCode());
            org.setName(firstOrg.getName());
            account.setOrg(org);
        }
        account.setPosts(person.getPosts());
        context.setDomainData(person);
    }
}
