package io.zz.iam.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.base.Strings;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.iam.permission.dao.RoleMapper;
import io.zz.iam.permission.dao.AccountRoleMapper;
import io.zz.iam.permission.entity.Role;
import io.zz.iam.permission.entity.AccountRole;
import io.zz.iam.account.dao.AccountMapper;
import io.zz.iam.account.dao.AccountProfileMapper;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.entity.AccountProfile;
import io.zz.iam.account.event.inner.AccountEventCode;
import io.zz.iam.account.event.inner.payload.AccountUpsertedPayload;
import io.zz.iam.account.service.AccountBeanConverter;
import io.zz.iam.account.service.AccountService;
import io.zz.iam.account.utils.PasswordUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl extends ServiceImpl<AccountMapper, Account> implements AccountService {

    private final EventProducer eventProducer;
    private final AccountBeanConverter accountBeanConverter;
    private final AccountRoleMapper accountRoleMapper;
    private final RoleMapper roleMapper;
    private final AccountProfileMapper accountProfileMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Account account = req.getAccount();
        Zssert.checkNonNull(account, "账户不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        if (account.getDomainType() == null) {
            account.setDomainType(DomainType.EMPLOYEE);
        }

        AccountDTO exist = Optional.ofNullable(account.getId())
                .map(e -> list(ListReq.builder().id(e).needPlain(true).build()).stream().findFirst().orElse(null))
                .orElse(null);
        ensureExisting(account, exist);

        boolean isChanged;
        String rawPassword = null;
        if (account.getId() == null) {
            Zssert.checkNonNull(account.getAppId(), "所属应用不能为空");
            Zssert.checkStringNotEmpty(account.getAccountName(), "账户名不能为空");
            ensureAccountNameUnique(account, exist);
            // 按人员主档开通账号时，同一人员在同一应用下只允许一个账号；domainId 为空的账号（如会员登录）不受限制
            if (account.getDomainId() != null) {
                Zssert.check(count(Wrappers.<Account>lambdaQuery()
                                .eq(Account::getAppId, account.getAppId())
                                .eq(Account::getDomainType, account.getDomainType())
                                .eq(Account::getDomainId, account.getDomainId())) == 0,
                        ResultCode.INVALID_PARAMS, "该人员在此应用下已存在账号");
            }
            if (Strings.isNullOrEmpty(account.getPassword())) {
                rawPassword = PasswordUtils.generateRandomPassword();
                account.setPassword(PasswordUtils.encode(rawPassword));
            } else {
                account.setPassword(PasswordUtils.encode(account.getPassword()));
            }
            if (account.getStatus() == null) {
                account.setStatus(EnableEnum.ENABLE);
            }
            account.setCreator(req.getOperator().getOperatorName());
            account.setCreatorId(req.getOperator().getOperatorId());
            account.setModifier(req.getOperator().getOperatorName());
            account.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(account);
        } else {
            // 编辑时校验同一应用下账户名唯一（排除自身）
            ensureAccountNameUnique(account, exist);
            // 编辑时密码留空表示不修改；resetPassword=true 则重新生成随机密码并写入
            if (req.isResetPassword()) {
                rawPassword = PasswordUtils.generateRandomPassword();
                account.setPassword(PasswordUtils.encode(rawPassword));
            }
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(account, "id");
            account.setModifier(req.getOperator().getOperatorName());
            account.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(account);
        }

        // 角色关联全量替换
        if (req.getRoleIds() != null) {
            accountRoleMapper.delete(Wrappers.<AccountRole>lambdaQuery().eq(AccountRole::getAccountId, account.getId()));
            if (!CollectionUtils.isEmpty(req.getRoleIds())) {
                List<AccountRole> inserts = req.getRoleIds().stream()
                        .map(roleId -> AccountRole.builder()
                                .accountId(account.getId())
                                .roleId(roleId)
                                .creator(req.getOperator().getOperatorName())
                                .creatorId(req.getOperator().getOperatorId())
                                .build())
                        .collect(Collectors.toList());
                accountRoleMapper.insert(inserts);
            }
            isChanged = true;
        }

        // 账号资料按需更新：已存在类型仅更新传入字段，未存在类型则插入，未传类型不受影响
        if (req.getProfiles() != null) {
            isChanged = updateProfiles(account.getId(), req.getProfiles(), req.getOperator()) || isChanged;
        }

        AccountDTO upserted = list(ListReq.builder().id(account.getId()).needProfiles(true).needPlain(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(AccountEventCode.ACCOUNT_UPSERTED,
                    AccountUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .account(upserted)
                .rawPassword(rawPassword)
                .build();
    }

    /** 编辑不存在的账号，或账号不在当前数据权限内时直接拒绝 */
    private void ensureExisting(Account account, AccountDTO exist) {
        Zssert.check(account.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "账号不存在或无数据权限");
    }

    /**
     * 校验 accountName 在同一应用(appId)下唯一（对应唯一键 iam_account_app_account_name）：
     * <ul>
     *   <li>编辑时未传 accountName 表示不修改，跳过校验；</li>
     *   <li>appId 取入参，缺失时回退到原账户（编辑场景）；</li>
     *   <li>排除自身 id，避免编辑自己时报冲突。</li>
     * </ul>
     */
    private void ensureAccountNameUnique(Account account, AccountDTO exist) {
        if (Strings.isNullOrEmpty(account.getAccountName())) {
            return;
        }
        Long appId = Optional.ofNullable(account.getAppId())
                .or(() -> Optional.ofNullable(exist).map(AccountDTO::getAppId))
                .orElse(null);
        Zssert.checkNonNull(appId, "所属应用不能为空");
        Zssert.check(count(Wrappers.<Account>lambdaQuery()
                        .eq(Account::getAppId, appId)
                        .eq(Account::getAccountName, account.getAccountName())
                        .ne(account.getId() != null, Account::getId, account.getId())) == 0,
                ResultCode.INVALID_PARAMS, "应用下账户名[{}]已存在", account.getAccountName());
    }

    /**
     * 账号资料按需更新：已存在类型仅更新传入的非空字段，未存在类型则插入，未传类型不受影响
     *
     * @param accountId   账号ID
     * @param profiles 目标资料（key 类型，value 变更内容）
     * @param operator 操作人
     * @return 是否发生实际变更
     */
    private boolean updateProfiles(Long accountId, Map<AccountProfile.ProfileType, AccountProfile> profiles,
                                   WebOperator operator) {
        Map<AccountProfile.ProfileType, AccountProfile> existing = accountProfileMapper.selectList(
                        Wrappers.<AccountProfile>lambdaQuery()
                                .eq(AccountProfile::getAccountId, accountId)
                                .in(AccountProfile::getProfileType, profiles.keySet()))
                .stream()
                .collect(Collectors.toMap(AccountProfile::getProfileType, Function.identity()));
        boolean changed = false;
        for (Map.Entry<AccountProfile.ProfileType, AccountProfile> entry : profiles.entrySet()) {
            AccountProfile value = entry.getValue();
            if (value == null) {
                continue;
            }
            AccountProfile.ProfileType profileType = entry.getKey();
            if (existing.get(profileType) == null) {
                changed |= accountProfileMapper.insert(AccountProfile.builder()
                        .accountId(accountId)
                        .profileType(profileType)
                        .profileValue(value.getProfileValue())
                        .status(value.getStatus() == null ? EnableEnum.ENABLE : value.getStatus())
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .build()) > 0;
            } else {
                // 已存在类型只携带传入的非空字段做局部更新
                AccountProfile patch = AccountProfile.builder().id(existing.get(profileType).getId()).build();
                patch.setProfileValue(value.getProfileValue());
                patch.setStatus(value.getStatus());
                if (MybatisPlusHelper.nonNullContent(patch, "id")) {
                    patch.setModifier(operator.getOperatorName());
                    patch.setModifierId(operator.getOperatorId());
                    changed |= accountProfileMapper.updateById(patch) > 0;
                }
            }
        }
        return changed;
    }

    @Override
    public IPage<AccountDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Account> wrapper = req.toQueryWrapper();
        IPage<Account> page = page(PageConverter.toMybatis(req, Account.class), wrapper);
        IPage<AccountDTO> converted = page.convert(account -> accountBeanConverter.fromAccount(account, req.getNeedPlain()));
        assemble(converted.getRecords(), req);
        return converted;
    }

    @Override
    public List<AccountDTO> list(ListReq req) {
        QueryWrapper<Account> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        // 是否对 @EncryptField 字段按 maskType 打码由 req.needPlain 决定：detail / upsert 等内部场景设 true 取明文，list / page 默认打码
        List<AccountDTO> records = list(wrapper).stream()
                .map(account -> accountBeanConverter.fromAccount(account, req.getNeedPlain()))
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Account.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /** 装配角色 / 资料，只读不落库；领域主体由登录流水线中的领域 loader 装配 */
    private void assemble(List<AccountDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> accountIds = records.stream().map(Account::getId).collect(Collectors.toSet());

        if (org.apache.commons.lang3.BooleanUtils.isTrue(req.getNeedRoles())) {
            Map<Long, List<Long>> roleIdMap = accountRoleMapper.selectList(Wrappers.<AccountRole>lambdaQuery()
                            .in(AccountRole::getAccountId, accountIds)
                            .last("limit 10000")).stream()
                    .collect(Collectors.groupingBy(AccountRole::getAccountId,
                            Collectors.mapping(AccountRole::getRoleId, Collectors.toList())));
            Set<Long> roleIds = roleIdMap.values().stream().flatMap(List::stream).collect(Collectors.toSet());
            Map<Long, Role> roleMap = CollectionUtils.isEmpty(roleIds) ? Map.of()
                    : roleMapper.selectList(Wrappers.<Role>lambdaQuery()
                            .in(Role::getId, roleIds)
                            .last("limit 10000")).stream()
                    .collect(Collectors.toMap(Role::getId, r -> r));
            records.forEach(e -> {
                List<Long> ids = roleIdMap.get(e.getId());
                if (!CollectionUtils.isEmpty(ids)) {
                    e.setRoles(ids.stream()
                            .map(roleMap::get)
                            .filter(java.util.Objects::nonNull)
                            .collect(Collectors.toList()));
                }
            });
        }

        if (org.apache.commons.lang3.BooleanUtils.isTrue(req.getNeedProfiles())) {
            Map<Long, Map<AccountProfile.ProfileType, AccountProfile>> profileMap = accountProfileMapper.selectList(
                            Wrappers.<AccountProfile>lambdaQuery()
                                    .in(AccountProfile::getAccountId, accountIds)
                                    .in(!CollectionUtils.isEmpty(req.getProfileTypes()), AccountProfile::getProfileType, req.getProfileTypes())
                                    .last("limit 10000")).stream()
                    .collect(Collectors.groupingBy(AccountProfile::getAccountId,
                            Collectors.toMap(AccountProfile::getProfileType, Function.identity())));
            records.forEach(e -> e.setProfiles(profileMap.get(e.getId())));
        }
    }
}
