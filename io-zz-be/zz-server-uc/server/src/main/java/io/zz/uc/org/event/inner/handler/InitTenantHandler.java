package io.zz.uc.org.event.inner.handler;

import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.uc.app.entity.App;
import io.zz.uc.app.service.AppService;
import io.zz.uc.org.entity.Org;
import io.zz.uc.org.event.inner.OrgEventCode;
import io.zz.uc.org.event.inner.payload.TenantUpsertedPayload;
import io.zz.uc.org.service.OrgService;
import io.zz.uc.org.service.TenantService;
import io.zz.uc.permission.entity.Resource;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.permission.service.ResourceService;
import io.zz.uc.permission.service.RoleService;
import io.zz.uc.sso.login.LoginType;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.service.UserService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;

/**
 * 租户新增初始化：
 * - 事件在租户新增与更新时都会广播，仅当 oldValue 为空（新增）才执行；
 * - 整体在一个事务内完成，失败整体回滚；每个步骤以「全局唯一 code / (appId, username)」为幂等键，
 *   重放或重复事件时全部跳过，无副作用；
 * - 以 uc-data.sql 中 SYS 租户为模板，为每个租户初始化一套独立数据：
 *   1 个根组织（超管用户归属，SSO 签发令牌依赖 orgId）
 *   1 个管理应用（appCode = 租户编码）
 *   一套资源菜单：系统管理(目录) / 用户管理 / 角色管理 / 应用管理 / 组织管理 / 岗位管理 / 菜单管理
 *   1 个超管角色（SUPER_ADMIN 特性 + 全量资源）
 *   1 个超管用户 admin（默认密码 admin123）
 * <p>
 * 注意：uc_app / uc_role / uc_org 的唯一键是全局的，故新建数据的 code 直接复用租户编码，
 * 借助租户编码全局唯一保证不冲突；账号用户名允许各租户相同，因为 uc_user 唯一键为 (app_id, username)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InitTenantHandler {

    /**
     * 初始化超管账号的默认密码，登录后应尽快修改
     */
    public static final String DEFAULT_PASSWORD = "admin123";

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_ROLE_NAME = "超级管理员";

    private final EventConsumer eventConsumer;
    private final PlatformTransactionManager transactionManager;
    private final OrgService orgService;
    private final AppService appService;
    private final ResourceService resourceService;
    private final RoleService roleService;
    private final UserService userService;

    public void onTenantEvent(Event event, EventConsumer.Context context) {
        TenantUpsertedPayload payload = event.normalize(TenantUpsertedPayload.class);
        TenantService.TenantDTO tenant = payload.getNewValue();
        if ( payload.getOldValue() != null) {
            return;
        }
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> initTenant(tenant));
    }

    /**
     * 事务内执行初始化，任何一步失败整体回滚
     */
    private void initTenant(TenantService.TenantDTO tenant) {
        WebOperator operator = WebOperator.SYS;
        String tenantCode = resolveCode(tenant);
        Long tenantId = tenant.getId();
        String tenantName = StringUtils.isNotBlank(tenant.getName()) ? tenant.getName() : tenantCode;
        log.info("初始化租户数据开始: id={}, code={}, name={}", tenantId, tenantCode, tenantName);

        // 1. 根组织（code 全局唯一，存在即复用）
        OrgService.OrgDTO rootOrg = orgService.list(OrgService.ListReq.builder()
                        .code(tenantCode)
                        .limitSize(1)
                        .build()).stream().findFirst().orElse(null);
        if (rootOrg == null) {
            rootOrg = orgService.upsert(OrgService.UpsertReq.builder()
                    .org(Org.builder()
                            .tenantId(tenantId)
                            .code(tenantCode)
                            .name(tenantName)
                            .status(EnableEnum.ENABLE)
                            .build())
                    .scene("租户初始化:根组织")
                    .operator(operator)
                    .build()).getOrg();
        }

        // 2. 管理应用（appCode 全局唯一，存在即复用）
        AppService.AppDTO app = appService.list(AppService.ListReq.builder()
                        .code(tenantCode)
                        .limitSize(1)
                        .build()).stream().findFirst().orElse(null);
        if (app == null) {
            app = appService.upsert(AppService.UpsertReq.builder()
                    .app(App.builder()
                            .tenantId(tenantId)
                            .code(tenantCode)
                            .name(tenantName + "管理后台")
                            .allowLoginTypes(Set.of(LoginType.USERNAME_PASSWORD))
                            .accessTokenTtl(7200)
                            .refreshTokenTtl(604800)
                            .status(EnableEnum.ENABLE)
                            .build())
                    .operator(operator)
                    .build()).getApp();
        }

        // 3. 基础资源菜单（按应用维度，存在即跳过）
        List<ResourceService.ResourceDTO> resources = resourceService.list(ResourceService.ListReq.builder()
                .appId(app.getId())
                .limitSize(1000)
                .build());
        if (resources.isEmpty()) {
            resources = initResources(tenantId, app.getId(), tenantName, operator);
        }

        // 4. 超管角色（code 全局唯一，存在即复用；拥有全部资源 + 超管特性）
        RoleService.RoleDTO adminRole = roleService.list(RoleService.ListReq.builder()
                        .code(tenantCode)
                        .limitSize(1)
                        .build()).stream().findFirst().orElse(null);
        if (adminRole == null) {
            adminRole = roleService.upsert(RoleService.UpsertReq.builder()
                    .role(Role.builder()
                            .tenantId(tenantId)
                            .name(ADMIN_ROLE_NAME)
                            .code(tenantCode)
                            .priority(1)
                            .status(EnableEnum.ENABLE)
                            .dataScope(DataScopeEnum.ALL)
                            .build())
                    .enableFeatures(Set.of(Role.Feature.SUPER_ADMIN))
                    .resourceIds(resources.stream().map(Resource::getId).toList())
                    .operator(operator)
                    .build()).getRole();
        }

        // 5. 超管用户（(appId, username) 唯一，存在即跳过）
        UserService.UserDTO adminUser = userService.list(UserService.ListReq.builder()
                        .appId(app.getId())
                        .username(ADMIN_USERNAME)
                        .limitSize(1)
                        .build()).stream().findFirst().orElse(null);
        if (adminUser == null) {
            userService.upsert(UserService.UpsertReq.builder()
                    .user(User.builder()
                            .tenantId(tenantId)
                            .username(ADMIN_USERNAME)
                            .password(DEFAULT_PASSWORD)
                            .nickName("管理员")
                            .gender(GenderEnum.MALE)
                            .appId(app.getId())
                            .orgId(rootOrg.getId())
                            .status(EnableEnum.ENABLE)
                            .build())
                    .roleIds(List.of(adminRole.getId()))
                    .operator(operator)
                    .build());
        }
        log.info("初始化租户数据完成: id={}, code={}", tenantId, tenantCode);
    }

    /**
     * 建一套基础资源：1 个目录 + 6 个菜单
     */
    private List<ResourceService.ResourceDTO> initResources(Long tenantId, Long appId, String tenantName,
                                                            WebOperator operator) {
        ResourceService.ResourceDTO root = createResource(tenantId, appId, null,
                "系统管理", 1, "setting", "/system", Resource.ResourceType.M, null, operator);
        return List.of(
                root,
                createResource(tenantId, appId, root.getId(),
                        "用户管理", 1, "user", "/system/user", Resource.ResourceType.C, "uc:user:list", operator),
                createResource(tenantId, appId, root.getId(),
                        "角色管理", 2, "role", "/system/role", Resource.ResourceType.C, "uc:role:list", operator),
                createResource(tenantId, appId, root.getId(),
                        "应用管理", 3, "app", "/system/app", Resource.ResourceType.C, "uc:app:list", operator),
                createResource(tenantId, appId, root.getId(),
                        "组织管理", 4, "org", "/system/org", Resource.ResourceType.C, "uc:org:list", operator),
                createResource(tenantId, appId, root.getId(),
                        "岗位管理", 5, "post", "/system/post", Resource.ResourceType.C, "uc:post:list", operator),
                createResource(tenantId, appId, root.getId(),
                        "菜单管理", 6, "menu", "/system/menu", Resource.ResourceType.C, "uc:resource:list", operator));
    }

    private ResourceService.ResourceDTO createResource(Long tenantId, Long appId, Long parentId, String name,
                                                       int priority, String icon, String path,
                                                       Resource.ResourceType type, String permission,
                                                       WebOperator operator) {
        return resourceService.upsert(ResourceService.UpsertReq.builder()
                .resource(Resource.builder()
                        .tenantId(tenantId)
                        .appId(appId)
                        .parentId(parentId)
                        .name(name)
                        .priority(priority)
                        .icon(icon)
                        .path(path)
                        .resourceType(type)
                        .permission(permission)
                        .status(EnableEnum.ENABLE)
                        .build())
                .scene("租户初始化:基础资源")
                .operator(operator)
                .build()).getResource();
    }

    /**
     * 租户编码为空（库唯一键不允许重复空串）时退化为 t{id} 兜底
     */
    private String resolveCode(TenantService.TenantDTO tenant) {
        return StringUtils.isNotBlank(tenant.getCode()) ? tenant.getCode() : "t" + tenant.getId();
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrgEventCode.TENANT_UPSERTED, this::onTenantEvent, "onTenantEvent@InitTenantHandler");
    }
}
