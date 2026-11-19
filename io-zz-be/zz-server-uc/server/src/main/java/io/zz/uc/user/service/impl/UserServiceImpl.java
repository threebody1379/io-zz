package io.zz.uc.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.base.Strings;
import io.zz.mdm.org.PostApi;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.isolation.OrgDataIsolation;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.uc.org.dao.OrgMapper;
import io.zz.uc.org.entity.Org;
import io.zz.uc.permission.dao.RoleMapper;
import io.zz.uc.permission.dao.UserRoleMapper;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.permission.entity.UserRole;
import io.zz.uc.user.dao.UserMapper;
import io.zz.uc.user.dao.UserProfileMapper;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.entity.UserProfile;
import io.zz.uc.user.event.inner.UserEventCode;
import io.zz.uc.user.event.inner.payload.UserUpsertedPayload;
import io.zz.uc.user.service.UserBeanConverter;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.utils.PasswordUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    /**
     * 数据范围 -> 部门可见性判定, 规则与查询侧 OrgDataIsolationHandler 的行级过滤保持一致
     */
    private static final Map<DataScopeEnum, BiPredicate<OrgDataIsolation, Long>> ORG_VISIBLE_CHECKER = Map.of(
            DataScopeEnum.ORG, (meta, orgId) -> Objects.equals(orgId, meta.getOrgId()),
            DataScopeEnum.SELF, (meta, orgId) -> Objects.equals(orgId, meta.getOrgId()),
            DataScopeEnum.ORG_AND_CHILD, (meta, orgId) -> visibleOrgIds(meta).contains(orgId),
            DataScopeEnum.CUSTOM, (meta, orgId) -> visibleOrgIds(meta).contains(orgId));

    private final EventProducer eventProducer;
    private final UserBeanConverter userBeanConverter;
    private final UserRoleMapper userRoleMapper;
    private final RoleMapper roleMapper;
    private final OrgMapper orgMapper;
    private final PostApi postApi;
    private final UserProfileMapper userProfileMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        User user = req.getUser();
        Zssert.checkNonNull(user, "用户不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");


        UserDTO exist = Optional.ofNullable(user.getId())
                .map(e -> list(ListReq.builder().id(e).needPlain(true).build()).stream().findFirst().orElse(null))
                .orElse(null);
        ensureOrg(user, exist);

        boolean isChanged;
        String rawPassword = null;
        if (user.getId() == null) {
            Zssert.checkNonNull(user.getAppId(), "所属应用不能为空");
            Zssert.checkStringNotEmpty(user.getUsername(), "用户名不能为空");
            ensureUsernameUnique(user, exist);
            if (Strings.isNullOrEmpty(user.getPassword())) {
                rawPassword = PasswordUtils.generateRandomPassword();
                user.setPassword(PasswordUtils.encode(rawPassword));
            } else {
                user.setPassword(PasswordUtils.encode(user.getPassword()));
            }
            if (user.getStatus() == null) {
                user.setStatus(EnableEnum.ENABLE);
            }
            user.setCreator(req.getOperator().getOperatorName());
            user.setCreatorId(req.getOperator().getOperatorId());
            user.setModifier(req.getOperator().getOperatorName());
            user.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(user);
        } else {
            // 编辑时校验同一应用下用户名唯一（排除自身）
            ensureUsernameUnique(user, exist);
            // 编辑时密码留空表示不修改；resetPassword=true 则重新生成随机密码并写入
            if (req.isResetPassword()) {
                rawPassword = PasswordUtils.generateRandomPassword();
                user.setPassword(PasswordUtils.encode(rawPassword));
            }
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(user, "id");
            user.setModifier(req.getOperator().getOperatorName());
            user.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(user);
        }

        // 角色关联全量替换
        if (req.getRoleIds() != null) {
            userRoleMapper.delete(Wrappers.<UserRole>lambdaQuery().eq(UserRole::getUserId, user.getId()));
            if (!CollectionUtils.isEmpty(req.getRoleIds())) {
                List<UserRole> inserts = req.getRoleIds().stream()
                        .map(roleId -> UserRole.builder()
                                .userId(user.getId())
                                .roleId(roleId)
                                .creator(req.getOperator().getOperatorName())
                                .creatorId(req.getOperator().getOperatorId())
                                .build())
                        .collect(Collectors.toList());
                userRoleMapper.insert(inserts);
            }
            isChanged = true;
        }

        // 用户资料按需更新：已存在类型仅更新传入字段，未存在类型则插入，未传类型不受影响
        if (req.getProfiles() != null) {
            isChanged = updateProfiles(user.getId(), req.getProfiles(), req.getOperator()) || isChanged;
        }

        UserDTO upserted = list(ListReq.builder().id(user.getId()).needProfiles(true).needPlain(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(UserEventCode.USER_UPSERTED,
                    UserUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .user(upserted)
                .rawPassword(rawPassword)
                .build();
    }

    /**
     * 新增/编辑用户时确保操作人对用户所属部门(user.orgId)有数据权限, 规则与查询侧行级过滤一致:
     * <ul>
     *   <li>编辑时 exist 为空说明该用户不在当前数据权限内(查询已被 org 插件过滤), 直接拒绝;</li>
     *   <li>无隔离上下文(内部调用/定时任务)或数据范围 ALL 时不限制;</li>
     *   <li>未指定部门时依次取原部门、操作人部门兜底, 避免新增后连自己都查不到;</li>
     *   <li>ORG/SELF 限定本部门, ORG_AND_CHILD/CUSTOM 限定可见部门集合.</li>
     * </ul>
     */
    private void ensureOrg(User user, UserDTO exist) {
        Zssert.check(user.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "用户不存在或无数据权限");
        OrgDataIsolation meta = DataIsolationContext.getOrg();
        if (meta == null || meta.getDataScope() == null || meta.getDataScope() == DataScopeEnum.ALL) {
            return;
        }
        Long orgId = Optional.ofNullable(user.getOrgId())
                .or(() -> Optional.ofNullable(exist).map(UserDTO::getOrgId))
                .orElse(meta.getOrgId());
        user.setOrgId(orgId);
        Zssert.check(ORG_VISIBLE_CHECKER.getOrDefault(meta.getDataScope(), (m, id) -> false).test(meta, orgId),
                ResultCode.INVALID_PARAMS, "无部门[{}]的数据权限", orgId);
    }

    private static Set<Long> visibleOrgIds(OrgDataIsolation meta) {
        return Optional.ofNullable(meta.getAllowOrgIds()).orElseGet(Set::of);
    }

    /**
     * 校验 username 在同一应用(appId)下唯一（对应唯一键 uc_user_app_username）：
     * <ul>
     *   <li>编辑时未传 username 表示不修改，跳过校验；</li>
     *   <li>appId 取入参，缺失时回退到原用户（编辑场景）；</li>
     *   <li>排除自身 id，避免编辑自己时报冲突。</li>
     * </ul>
     */
    private void ensureUsernameUnique(User user, UserDTO exist) {
        if (Strings.isNullOrEmpty(user.getUsername())) {
            return;
        }
        Long appId = Optional.ofNullable(user.getAppId())
                .or(() -> Optional.ofNullable(exist).map(UserDTO::getAppId))
                .orElse(null);
        Zssert.checkNonNull(appId, "所属应用不能为空");
        Zssert.check(count(Wrappers.<User>lambdaQuery()
                        .eq(User::getAppId, appId)
                        .eq(User::getUsername, user.getUsername())
                        .ne(user.getId() != null, User::getId, user.getId())) == 0,
                ResultCode.INVALID_PARAMS, "应用下用户名[{}]已存在", user.getUsername());
    }

    /**
     * 用户资料按需更新：已存在类型仅更新传入的非空字段，未存在类型则插入，未传类型不受影响
     *
     * @param userId   用户ID
     * @param profiles 目标资料（key 类型，value 变更内容）
     * @param operator 操作人
     * @return 是否发生实际变更
     */
    private boolean updateProfiles(Long userId, Map<UserProfile.ProfileType, UserProfile> profiles,
                                   WebOperator operator) {
        Map<UserProfile.ProfileType, UserProfile> existing = userProfileMapper.selectList(
                        Wrappers.<UserProfile>lambdaQuery()
                                .eq(UserProfile::getUserId, userId)
                                .in(UserProfile::getProfileType, profiles.keySet()))
                .stream()
                .collect(Collectors.toMap(UserProfile::getProfileType, Function.identity()));
        boolean changed = false;
        for (Map.Entry<UserProfile.ProfileType, UserProfile> entry : profiles.entrySet()) {
            UserProfile value = entry.getValue();
            if (value == null) {
                continue;
            }
            UserProfile.ProfileType profileType = entry.getKey();
            if (existing.get(profileType) == null) {
                changed |= userProfileMapper.insert(UserProfile.builder()
                        .userId(userId)
                        .profileType(profileType)
                        .profileValue(value.getProfileValue())
                        .status(value.getStatus() == null ? EnableEnum.ENABLE : value.getStatus())
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .build()) > 0;
            } else {
                // 已存在类型只携带传入的非空字段做局部更新
                UserProfile patch = UserProfile.builder().id(existing.get(profileType).getId()).build();
                patch.setProfileValue(value.getProfileValue());
                patch.setStatus(value.getStatus());
                if (MybatisPlusHelper.nonNullContent(patch, "id")) {
                    patch.setModifier(operator.getOperatorName());
                    patch.setModifierId(operator.getOperatorId());
                    changed |= userProfileMapper.updateById(patch) > 0;
                }
            }
        }
        return changed;
    }

    @Override
    public IPage<UserDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<User> wrapper = req.toQueryWrapper();
        IPage<User> page = page(PageConverter.toMybatis(req, User.class), wrapper);
        IPage<UserDTO> converted = page.convert(user -> userBeanConverter.fromUser(user, req.getNeedPlain()));
        assemble(converted.getRecords(), req);
        return converted;
    }

    @Override
    public List<UserDTO> list(ListReq req) {
        QueryWrapper<User> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        // 是否对 @EncryptField 字段按 maskType 打码由 req.needPlain 决定：detail / upsert 等内部场景设 true 取明文，list / page 默认打码
        List<UserDTO> records = list(wrapper).stream()
                .map(user -> userBeanConverter.fromUser(user, req.getNeedPlain()))
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(User.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    private void assemble(List<UserDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> userIds = records.stream().map(User::getId).collect(Collectors.toSet());

        // 所属部门
        if (BooleanUtils.isTrue(req.getNeedOrg())) {
            Set<Long> orgIds = records.stream()
                    .map(User::getOrgId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!orgIds.isEmpty()) {
                Map<Long, Org> orgMap = orgMapper.selectList(Wrappers.<Org>lambdaQuery()
                                .in(Org::getId, orgIds)
                                .last("limit 10000")).stream()
                        .collect(Collectors.toMap(Org::getId, Function.identity()));
                records.forEach(e -> e.setOrg(orgMap.get(e.getOrgId())));
            }
        }

        // 岗位列表：按 post_codes 从主数据批量回显
        if (BooleanUtils.isTrue(req.getNeedPosts())) {
            Set<String> codes = records.stream()
                    .map(User::getPostCodes)
                    .filter(Objects::nonNull)
                    .flatMap(Set::stream)
                    .collect(Collectors.toSet());
            if (!codes.isEmpty()) {
                Map<String, PostApi.PostVO> postMap = postApi.list(PostApi.ListReq.builder()
                                .codes(codes)
                                .limitSize(codes.size())
                                .build()).stream()
                        .collect(Collectors.toMap(PostApi.PostVO::getCode, Function.identity()));
                records.forEach(e -> e.setPosts(e.getPostCodes() == null ? null : e.getPostCodes().stream()
                        .map(postMap::get)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toList())));
            }
        }

        if (BooleanUtils.isTrue(req.getNeedRoles())) {
            Map<Long, List<Long>> roleIdMap = userRoleMapper.selectList(Wrappers.<UserRole>lambdaQuery()
                            .in(UserRole::getUserId, userIds)
                            .last("limit 10000")).stream()
                    .collect(Collectors.groupingBy(UserRole::getUserId,
                            Collectors.mapping(UserRole::getRoleId, Collectors.toList())));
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

        if (BooleanUtils.isTrue(req.getNeedProfiles())) {
            Map<Long, Map<UserProfile.ProfileType, UserProfile>> profileMap = userProfileMapper.selectList(Wrappers.<UserProfile>lambdaQuery()
                            .in(UserProfile::getUserId, userIds)
                            .in(!CollectionUtils.isEmpty(req.getProfileTypes()), UserProfile::getProfileType, req.getProfileTypes())
                            .last("limit 10000")).stream()
                    .collect(Collectors.groupingBy(UserProfile::getUserId,
                            Collectors.toMap(UserProfile::getProfileType, Function.identity())));
            records.forEach(e -> e.setProfiles(profileMap.get(e.getId())));
        }
    }
}
