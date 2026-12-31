package io.zz.iam.permission.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import io.zz.iam.permission.dao.ResourceMapper;
import io.zz.iam.permission.dao.RoleMapper;
import io.zz.iam.permission.dao.RoleResourceMapper;
import io.zz.iam.permission.dao.AccountRoleMapper;
import io.zz.iam.permission.entity.Resource;
import io.zz.iam.permission.entity.Role;
import io.zz.iam.permission.entity.RoleResource;
import io.zz.iam.permission.entity.AccountRole;
import io.zz.iam.permission.event.inner.PermissionEventCode;
import io.zz.iam.permission.event.inner.payload.RoleUpsertedPayload;
import io.zz.iam.permission.service.PermissionBeanConverter;
import io.zz.iam.permission.service.RoleService;
import io.zz.iam.account.dao.AccountMapper;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.service.AccountBeanConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoleServiceImpl extends ServiceImpl<RoleMapper, Role> implements RoleService {

    private final EventProducer eventProducer;
    private final PermissionBeanConverter permissionBeanConverter;
    private final RoleResourceMapper roleResourceMapper;
    private final ResourceMapper resourceMapper;
    private final AccountRoleMapper accountRoleMapper;
    private final AccountMapper accountMapper;
    private final AccountBeanConverter accountBeanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Role role = req.getRole();
        Zssert.checkNonNull(role, "角色不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(role.getName(), "角色名称不能为空");

        RoleDTO exist = Optional.ofNullable(role.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        // 特性位：开启/关闭（未传则保持不变）
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Role::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature,
                    Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature,
                    Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            role.setFeature(feature);
        }

        // 维护层级路径
        if (role.getParentId() != null) {
            Zssert.check(!role.getParentId().equals(role.getId()), ResultCode.INVALID_PARAMS, "父角色不能是自己");
            Role parent = getById(role.getParentId());
            Zssert.check(parent != null, ResultCode.INVALID_PARAMS, "父角色不存在");
            role.setIdPath(Optional.ofNullable(parent.getIdPath())
                    .map(path -> path + ";" + role.getParentId())
                    .orElse(String.valueOf(role.getParentId())));
        } else {
            role.setIdPath(null);
        }

        boolean isChanged;
        if (role.getId() == null) {
            if (role.getCode() != null) {
                Zssert.check(count(Wrappers.<Role>lambdaQuery().eq(Role::getCode, role.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "角色编码[{}]已存在", role.getCode());
            }
            role.setCreator(req.getOperator().getOperatorName());
            role.setCreatorId(req.getOperator().getOperatorId());
            role.setModifier(req.getOperator().getOperatorName());
            role.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(role);
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(role, "id");
            role.setModifier(req.getOperator().getOperatorName());
            role.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(role);
        }

        // 资源关联全量替换
        if (req.getResourceIds() != null) {
            roleResourceMapper.delete(Wrappers.<RoleResource>lambdaQuery().eq(RoleResource::getRoleId, role.getId()));
            if (!CollectionUtils.isEmpty(req.getResourceIds())) {
                List<RoleResource> inserts = req.getResourceIds().stream()
                        .map(resourceId -> RoleResource.builder()
                                .roleId(role.getId())
                                .resourceId(resourceId)
                                .creator(req.getOperator().getOperatorName())
                                .creatorId(req.getOperator().getOperatorId())
                                .build())
                        .collect(Collectors.toList());
                roleResourceMapper.insert(inserts);
            }
            isChanged = true;
        }

        RoleDTO upserted = list(ListReq.builder().id(role.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(PermissionEventCode.ROLE_UPSERTED,
                    RoleUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .role(upserted)
                .build();
    }

    @Override
    public IPage<RoleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("idPath__ASC", "priority__ASC"));
        }
        QueryWrapper<Role> wrapper = req.toQueryWrapper();
        IPage<Role> page = page(PageConverter.toMybatis(req, Role.class), wrapper);
        IPage<RoleDTO> converted = page.convert(permissionBeanConverter::fromRole);
        assemble(converted.getRecords(), req);
        return converted;
    }

    @Override
    public List<RoleDTO> list(ListReq req) {
        QueryWrapper<Role> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (CollectionUtils.isEmpty(req.getOrderByAsc())) {
            wrapper.lambda().orderByAsc(Role::getIdPath).orderByAsc(Role::getPriority);
        } else {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<RoleDTO> records = list(wrapper).stream()
                .map(permissionBeanConverter::fromRole)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Role.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public List<RoleTreeNodeDTO> tree(TreeReq treeReq) {
        // direction 不为空：按 rootId 的 idPath 解析祖先链 / 子孙范围，再构建树
        if (treeReq.getDirection() != null) {
            Long rootId = treeReq.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            Role root = getById(rootId);
            Zssert.check(root != null, ResultCode.INVALID_PARAMS, "角色不存在");
            // 祖先：idPath 即祖先链（含自身）；子孙：idPath 命中 ";rootId;" 片段
            Set<Long> ids = treeReq.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<Role>lambdaQuery()
                    .like(Role::getIdPath, ";" + rootId + ";")
                    .last("limit 10000")).stream()
                    .map(Role::getId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            ids.add(rootId);
            // 与调用方传入的 ids 取交集，保持既有过滤语义
            if (treeReq.getIds() != null) {
                ids.retainAll(treeReq.getIds());
            }
            if (ids.isEmpty()) {
                return List.of();
            }
            treeReq.setIds(ids);
        }
        List<RoleTreeNodeDTO> roles = list(treeReq).stream()
                .map(permissionBeanConverter::roleToTree)
                .toList();

        // direction 模式为局部祖先链 / 子树，根节点按「parentId 不在集合中」自动识别
        return TreeUtils.buildTree(roles, treeReq.getDirection() == null ? treeReq.getRootId() : null);
    }

    @Override
    public Map<Long, List<Role>> listAccountRoles(Set<Long> accountIds) {
        Zssert.check(!CollectionUtils.isEmpty(accountIds), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        List<AccountRole> accountRoles = accountRoleMapper.selectList(Wrappers.<AccountRole>lambdaQuery()
                        .in(AccountRole::getAccountId, accountIds)
                        .last("limit 10000"));
        if (CollectionUtils.isEmpty(accountRoles)) {
            return Map.of();
        }
        // 每个账户绑定的角色ID集合
        Map<Long, Set<Long>> accountRoleIds = accountRoles.stream()
                .collect(Collectors.groupingBy(AccountRole::getAccountId,
                        Collectors.mapping(AccountRole::getRoleId, Collectors.toSet())));
        // 收集所有需要查询的角色ID（绑定角色 + 沿 idPath 向上的祖先角色）
        Set<Long> directRoleIds = accountRoleIds.values().stream()
                .flatMap(Set::stream)
                .collect(Collectors.toSet());
        Set<Long> allRoleIds = new HashSet<>(directRoleIds);
        list(Wrappers.<Role>lambdaQuery().in(Role::getId, directRoleIds).last("limit 10000")).stream()
                .map(Role::getIdPath)
                .filter(Objects::nonNull)
                .flatMap(path -> Arrays.stream(path.split(";")))
                .filter(StringUtils::isNotBlank)
                .map(Long::valueOf)
                .forEach(allRoleIds::add);
        Map<Long, Role> roleMap = list(Wrappers.<Role>lambdaQuery().in(Role::getId, allRoleIds).last("limit 10000")).stream()
                .collect(Collectors.toMap(r -> r.getId(), r -> r));
        // 组装每个账户的角色列表（绑定角色 + 祖先角色）
        Map<Long, List<Role>> result = new HashMap<>(accountRoleIds.size());
        accountRoleIds.forEach((uid, roleIds) -> {
            Set<Long> fullIds = new HashSet<>(roleIds);
            roleIds.stream()
                    .map(roleMap::get)
                    .filter(Objects::nonNull)
                    .map(Role::getIdPath)
                    .filter(Objects::nonNull)
                    .flatMap(path -> Arrays.stream(path.split(";")))
                    .filter(StringUtils::isNotBlank)
                    .map(Long::valueOf)
                    .forEach(fullIds::add);
            result.put(uid, fullIds.stream()
                    .map(roleMap::get)
                    .filter(Objects::nonNull)
                    .toList());
        });
        return result;
    }

    private void assemble(List<RoleDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> roleIds = records.stream().map(Role::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedResourceIds()) || BooleanUtils.isTrue(req.getNeedResources())) {
            Map<Long, List<Long>> resourceIdMap = roleResourceMapper.selectList(Wrappers.<RoleResource>lambdaQuery()
                            .in(RoleResource::getRoleId, roleIds)
                            .last("limit 10000")).stream()
                    .collect(Collectors.groupingBy(RoleResource::getRoleId,
                            Collectors.mapping(RoleResource::getResourceId, Collectors.toList())));
            records.forEach(e -> e.setResourceIds(resourceIdMap.get(e.getId())));
            if (BooleanUtils.isTrue(req.getNeedResources())){
            Set<Long> resourceIds = resourceIdMap.values().stream().flatMap(List::stream).collect(Collectors.toSet());
            Map<Long, Resource> resourceMap = CollectionUtils.isEmpty(resourceIds) ? Map.of()
                    : resourceMapper.selectList(Wrappers.<Resource>lambdaQuery()
                            .in(Resource::getId, resourceIds)
                            .last("limit 10000")).stream()
                    .collect(Collectors.toMap(Resource::getId, m -> m));
            records.forEach(e -> {
                List<Long> ids = resourceIdMap.get(e.getId());
                if (!CollectionUtils.isEmpty(ids)) {
                    e.setResources(ids.stream()
                            .map(resourceMap::get)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toList()));
                }
            });
            }
        }
        // 角色下的账户：按 iam_account_role 关联批量回填（仅本角色成员，不扩散到子孙角色）
        if (BooleanUtils.isTrue(req.getNeedAccounts())) {
            Map<Long, List<Long>> roleAccountIds = accountRoleMapper.selectList(Wrappers.<AccountRole>lambdaQuery()
                            .in(AccountRole::getRoleId, roleIds)
                            .last("limit 10000")).stream()
                    .collect(Collectors.groupingBy(AccountRole::getRoleId,
                            Collectors.mapping(AccountRole::getAccountId, Collectors.toList())));
            Set<Long> accountIds = roleAccountIds.values().stream().flatMap(List::stream).collect(Collectors.toSet());
            Map<Long, Account> accountMap = CollectionUtils.isEmpty(accountIds) ? Map.of()
                    : accountMapper.selectList(Wrappers.<Account>lambdaQuery()
                            .in(Account::getId, accountIds)
                            .last("limit 10000")).stream()
                    .collect(Collectors.toMap(Account::getId, m -> m));
            // 直接复用 account 域转换器：角色成员属对外输出，needPlain=false（加密字段打码）
            records.forEach(e -> e.setAccounts(roleAccountIds.getOrDefault(e.getId(), List.of()).stream()
                    .map(accountMap::get)
                    .filter(Objects::nonNull)
                    .map(account -> accountBeanConverter.fromAccount(account, false))
                    .collect(Collectors.toList())));
        }
    }
}
