package io.zz.flow.instance.runtime;

import io.zz.iam.account.AccountApi;
import io.zz.mdm.person.PersonApi;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.common.web.context.ZzContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

/**
 * flow 人员口径解析器：统一把 IAM 账号映射到 MDM 人员，并集中查询人员档案。
 *
 * <p>flow 的业务主体统一使用 {@code md_person.id}；IAM 账号ID仅用于登录审计与角色成员关系。
 */
@Component
@RequiredArgsConstructor
public class PersonResolver {

    private final AccountApi accountApi;
    private final PersonApi personApi;

    /** 账号ID → 人员ID 缓存：账号绑定的领域对象不变，解析一次即可复用。 */
    private final ConcurrentMap<Long, Long> accountPersonCache = new ConcurrentHashMap<>();

    /**
     * 取当前操作人的人员ID：优先读登录上下文里的 ZzAccount.domainId，
     * 异步 / MQ / 定时任务等无上下文场景再回退按账号ID查询并缓存。
     * <p>系统操作（operatorId=0）直接返回 0，不查账号域。
     */
    public Long requirePersonId(WebOperator operator, String msg) {
        Long accountId = operator == null ? null : operator.getOperatorId();
        Zssert.checkNonNull(accountId, msg);
        if (Objects.equals(accountId, 0L)) {
            return 0L;
        }
        Long personId = currentPersonId(accountId);
        if (personId == null) {
            personId = personIdByAccountId(accountId);
        }
        Zssert.checkNonNull(personId, msg);
        return personId;
    }

    /** 当前请求登录上下文中的人员ID；账号不一致时不采用，避免代操作串号。 */
    private Long currentPersonId(Long accountId) {
        return ZzContext.getAccountOpt()
                .filter(account -> Objects.equals(account.getAccountId(), accountId))
                .map(ZzAccount::getDomainId)
                .filter(Objects::nonNull)
                .orElse(null);
    }

    /** 按人员ID查单个人员，不存在返回 null。 */
    public PersonApi.PersonVO person(Long personId) {
        if (personId == null) {
            return null;
        }
        return persons(List.of(personId)).get(personId);
    }

    /** 按人员ID批量查人员，保持入参顺序，查不到的人不返回。 */
    public Map<Long, PersonApi.PersonVO> persons(Collection<Long> personIds) {
        if (CollectionUtils.isEmpty(personIds)) {
            return Map.of();
        }
        Set<Long> ids = personIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<PersonApi.PersonVO> records = personApi.list(PersonApi.ListReq.builder()
                .ids(ids)
                .limitSize(Math.max(ids.size(), 200))
                .build());
        if (CollectionUtils.isEmpty(records)) {
            return Map.of();
        }
        Map<Long, PersonApi.PersonVO> result = new LinkedHashMap<>();
        for (PersonApi.PersonVO record : records) {
            if (record != null && record.getId() != null) {
                result.put(record.getId(), record);
            }
        }
        return result;
    }

    /** 人员显示名：姓名 → 人员编码 → ID，保证非空。 */
    public String displayName(PersonApi.PersonVO person) {
        if (person == null) {
            return null;
        }
        String name = org.apache.commons.lang3.StringUtils.defaultIfBlank(person.getName(), person.getCode());
        return org.apache.commons.lang3.StringUtils.defaultIfBlank(name, String.valueOf(person.getId()));
    }

    /** 人员主组织ID：按人员主数据 prio 排序后的第一个组织。 */
    public Long firstOrgId(PersonApi.PersonVO person) {
        if (person == null || CollectionUtils.isEmpty(person.getOrgs())) {
            return null;
        }
        return person.getOrgs().getFirst().getId();
    }

    /** 账号ID → 人员ID；仅企业内部员工账号参与 flow 审批。 */
    public Long personIdByAccountId(Long accountId) {
        if (accountId == null) {
            return null;
        }
        return accountPersonCache.computeIfAbsent(accountId,
                id -> personIdsByAccountIds(List.of(id)).get(id));
    }

    /**
     * 批量账号ID → 人员ID，保持入参顺序。
     *
     * <p>角色成员、部门主管来自 IAM/组织主档时仍是账号ID，进入 flow 前统一在这里转换。
     */
    public Map<Long, Long> personIdsByAccountIds(Collection<Long> accountIds) {
        if (CollectionUtils.isEmpty(accountIds)) {
            return Map.of();
        }
        Set<Long> ids = accountIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<AccountApi.AccountVO> accounts = accountApi.list(AccountApi.ListByIdsReq.builder()
                .ids(ids)
                .build());
        if (CollectionUtils.isEmpty(accounts)) {
            return Map.of();
        }
        Map<Long, Long> result = new LinkedHashMap<>();
        for (AccountApi.AccountVO account : accounts) {
            if (account == null || account.getId() == null) {
                continue;
            }
            if (account.getDomainType() == DomainType.EMPLOYEE && account.getDomainId() != null) {
                result.put(account.getId(), account.getDomainId());
            }
        }
        return result;
    }

    /** 按入参顺序返回映射后的人员ID，自动去重，忽略无法映射的账号。 */
    public List<Long> orderedPersonIds(Collection<Long> accountIds) {
        if (CollectionUtils.isEmpty(accountIds)) {
            return List.of();
        }
        return accountIds.stream()
                .map(this::personIdByAccountId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
    }
}
