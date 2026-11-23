package io.zz.ticket.ticket.processor;

import io.zz.iam.account.AccountApi;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.common.web.context.ZzContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 工单人员口径解析器：登录态只给账号ID，这里统一映射到 MDM 人员ID。
 *
 * <p>工单处理人与 flow 工作组契约保持一致，统一使用 {@code md_person.id}；
 * 账号与人员绑定不变，解析结果做本地缓存，避免每个动作都跨服务查询。
 */
@Component
@RequiredArgsConstructor
public class TicketPersonResolver {

    private final AccountApi accountApi;

    private final ConcurrentMap<Long, Long> accountPersonCache = new ConcurrentHashMap<>();

    /**
     * 取当前操作人的人员ID：优先读登录上下文里的 ZzAccount.domainId，
     * 异步 / MQ / 定时任务等无上下文场景再回退按账号ID查询并缓存。
     */
    public Long requirePersonId(WebOperator operator, String msg) {
        Long accountId = operator == null ? null : operator.getOperatorId();
        Zssert.checkNonNull(accountId, msg);
        if (Objects.equals(accountId, 0L)) {
            return 0L;
        }
        Long personId = ZzContext.getAccountOpt()
                .filter(account -> Objects.equals(account.getAccountId(), accountId))
                .map(ZzAccount::getDomainId)
                .filter(Objects::nonNull)
                .orElseGet(() -> personIdByAccountId(accountId));
        Zssert.checkNonNull(personId, msg);
        return personId;
    }

    /** 账号ID → 人员ID；仅企业内部员工账号参与工单派单 / 认领。 */
    public Long personIdByAccountId(Long accountId) {
        if (accountId == null) {
            return null;
        }
        return accountPersonCache.computeIfAbsent(accountId,
                id -> accountApi.list(AccountApi.ListByIdsReq.builder().ids(Set.of(id)).build())
                        .stream()
                        .filter(Objects::nonNull)
                        .filter(account -> account.getDomainType() == DomainType.EMPLOYEE)
                        .map(AccountApi.AccountVO::getDomainId)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(null));
    }
}
