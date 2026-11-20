package io.zz.uc.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.base.Strings;
import io.zz.mdm.org.MdmOrgApi;
import io.zz.mdm.person.PersonApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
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
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    private final EventProducer eventProducer;
    private final UserBeanConverter userBeanConverter;
    private final UserRoleMapper userRoleMapper;
    private final RoleMapper roleMapper;
    private final PersonApi personApi;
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
        ensureExisting(user, exist);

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

    /** 编辑不存在的账号，或账号不在当前数据权限内时直接拒绝 */
    private void ensureExisting(User user, UserDTO exist) {
        Zssert.check(user.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "用户不存在或无数据权限");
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
        resolvePersonIds(req);
        QueryWrapper<User> wrapper = req.toQueryWrapper();
        IPage<User> page = page(PageConverter.toMybatis(req, User.class), wrapper);
        IPage<UserDTO> converted = page.convert(user -> userBeanConverter.fromUser(user, req.getNeedPlain()));
        assemble(converted.getRecords(), req);
        return converted;
    }

    @Override
    public List<UserDTO> list(ListReq req) {
        resolvePersonIds(req);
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

    /** 姓名 / 性别 / 部门 / 关键字等人员条件：先查主数据拿到人员ID，再收敛账号 */
    private void resolvePersonIds(ListReq req) {
        if (StringUtils.isBlank(req.getNickName()) && req.getGender() == null
                && req.getOrgId() == null && StringUtils.isBlank(req.getKeyNo())) {
            return;
        }
        List<PersonApi.PersonVO> persons = personApi.list(PersonApi.ListReq.builder()
                .nameLike(StringUtils.isBlank(req.getNickName()) ? null : req.getNickName())
                .gender(req.getGender())
                .orgIds(req.getOrgId() == null ? null : Collections.singleton(req.getOrgId()))
                .keyword(req.getKeyNo())
                .limitSize(10000)
                .build());
        req.setPersonIds(persons.stream().map(PersonApi.PersonVO::getId).collect(Collectors.toSet()));
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(User.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /** 装配主数据人员基本信息（姓名 / 性别 / 头像 / 组织 / 岗位），只读不落库 */
    private void assemble(List<UserDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> userIds = records.stream().map(User::getId).collect(Collectors.toSet());

        Set<Long> personIds = records.stream()
                .map(User::getPersonId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!personIds.isEmpty()) {
            Map<Long, PersonApi.PersonVO> personMap = personApi.list(PersonApi.ListReq.builder()
                            .ids(personIds)
                            .limitSize(Math.max(personIds.size(), 200))
                            .build())
                    .stream()
                    .collect(Collectors.toMap(PersonApi.PersonVO::getId, Function.identity(), (a, b) -> a));
            records.forEach(e -> {
                PersonApi.PersonVO person = personMap.get(e.getPersonId());
                if (person == null) {
                    return;
                }
                e.setPerson(person);
                e.setNickName(person.getName());
                e.setGender(person.getGender());
                PersonApi.OrgVO firstOrg = CollectionUtils.isEmpty(person.getOrgs()) ? null : person.getOrgs().getFirst();
                e.setOrgId(firstOrg == null ? null : firstOrg.getId());
                if (firstOrg != null) {
                    MdmOrgApi.OrgVO org = new MdmOrgApi.OrgVO();
                    org.setId(firstOrg.getId());
                    org.setCode(firstOrg.getCode());
                    org.setName(firstOrg.getName());
                    e.setOrg(org);
                }
                e.setPosts(person.getPosts());
            });
        }

        if (org.apache.commons.lang3.BooleanUtils.isTrue(req.getNeedRoles())) {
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

        if (org.apache.commons.lang3.BooleanUtils.isTrue(req.getNeedProfiles())) {
            Map<Long, Map<UserProfile.ProfileType, UserProfile>> profileMap = userProfileMapper.selectList(
                            Wrappers.<UserProfile>lambdaQuery()
                                    .in(UserProfile::getUserId, userIds)
                                    .in(!CollectionUtils.isEmpty(req.getProfileTypes()), UserProfile::getProfileType, req.getProfileTypes())
                                    .last("limit 10000")).stream()
                    .collect(Collectors.groupingBy(UserProfile::getUserId,
                            Collectors.toMap(UserProfile::getProfileType, Function.identity())));
            records.forEach(e -> e.setProfiles(profileMap.get(e.getId())));
        }
    }
}
