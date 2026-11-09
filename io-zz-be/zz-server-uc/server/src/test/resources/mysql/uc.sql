-- 统一用户中心(rbac权限/用户登录管理)建表脚本

-- 组织部门
create table `uc_org`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)  not null default '' comment '部门编码',
    `name`        varchar(128) not null default '' comment '部门名称',
    `parent_id`   bigint unsigned null default null comment '上级部门，根节点为 null',
    `id_path`     varchar(512) not null default '' comment 'id路径 分号: 分割',
    `priority`    int          not null default 0 comment '显示顺序',
    `mobile`      varchar(32)  not null default '' comment '联系电话',
    `email`       varchar(128) not null default '' comment '邮箱',
    `address`     varchar(256) not null default '' comment '地址',
    `leader_id`   bigint unsigned null default null comment '部门主管用户ID',
    `status`      varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建者id',
    `creator`     varchar(64)  not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_org_code` (`code`, `tenant_id`),
    KEY           `idx_uc_org_parent_id` (`parent_id`),
    KEY           `idx_uc_org_leader_id` (`leader_id`)
) comment = '组织部门';

-- 岗位
create table `uc_post`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)  not null default '' comment '岗位编码',
    `name`        varchar(128) not null default '' comment '岗位名称',
    `priority`    int          not null default 0 comment '显示顺序',
    `status`      varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建者id',
    `creator`     varchar(64)  not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_post_code` (`code`, `tenant_id`)
) comment = '岗位';

-- 租户
create table `uc_tenant`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)  not null default '' comment '租户编码',
    `name`        varchar(128) not null default '' comment '租户名称',
    `type`        varchar(16)  not null default 'SYS' comment '租户类型：SYS / TENANT',
    `contact`     varchar(64)  not null default '' comment '联系人',
    `email`       varchar(128) not null default '' comment '邮箱',
    `address`     varchar(256) not null default '' comment '地址',
    `websites`    json null comment '网站列表',
    `expire_time` datetime(3)  null comment '过期时间',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建者id',
    `creator`     varchar(64)  not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_tenant_code` (`code`)
) comment = '租户';

-- 资源（菜单/按钮等）
create table `uc_resource`
(
    `id`            bigint unsigned primary key auto_increment,
    `name`          varchar(128) not null default '' comment '资源名称',
    `parent_id`     bigint unsigned null default null comment '父资源ID，根节点为 null',
    `id_path`       varchar(512) not null default '' comment 'id路径 分号: 分割',
    `app_id`        bigint unsigned not null default 0 comment '所属应用ID',
    `priority`      int          not null default 0 comment '显示顺序',
    `icon`          varchar(256) not null default '' comment '资源图标',
    `path`          varchar(256) not null default '' comment '路由地址',
    `params`        json null comment '路由参数，键值对形式',
    `resource_type` varchar(8)   not null default 'M' comment '类型：M目录 / C菜单 / F按钮',
    `permission`    varchar(128) not null default '' comment '权限字符串, eg: admin:sms:list',
    `status`        varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`     bigint not null default 0 comment '租户',

    `feature`       bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`           json null comment '额外信息, 使用json便于查询',
    `creator_id`    bigint       not null comment '创建者id',
    `creator`       varchar(64)  not null comment '创建者',
    `create_time`   datetime(3)         not null default current_timestamp(3),
    `modifier_id`   bigint null comment '更新者id',
    `modifier`      varchar(64) null comment '更新者',
    `modify_time`   datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    KEY             `idx_uc_resource_parent_id` (`parent_id`),
    KEY             `idx_uc_resource_app_id` (`app_id`)
) comment = '资源';

-- 角色
create table `uc_role`
(
    `id`                 bigint unsigned primary key auto_increment,
    `parent_id`          bigint unsigned null default null comment '父角色ID，根节点为 null',
    `id_path`            varchar(512) not null default '' comment 'id路径 分号: 分割',
    `name`               varchar(128) not null default '' comment '名称',
    `code`               varchar(64)  not null default '' comment '用户输入 eg: admin',
    `priority`           int          not null default 0 comment '排序',
    `status`             varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `data_scope`         varchar(32)  not null default 'ALL' comment '数据范围：ALL / ORG / ORG_AND_CHILD / CUSTOM / SELF',
    `data_scope_org_ids` json null comment '自定义数据范围时记录的orgIds',

    `tenant_id`          bigint not null default 0 comment '租户',

    `feature`            bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`                json null comment '额外信息, 使用json便于查询',
    `creator_id`         bigint       not null comment '创建者id',
    `creator`            varchar(64)  not null comment '创建者',
    `create_time`        datetime(3)         not null default current_timestamp(3),
    `modifier_id`        bigint null comment '更新者id',
    `modifier`           varchar(64) null comment '更新者',
    `modify_time`        datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_role_code` (`code`, `tenant_id`),
    KEY                  `idx_uc_role_parent_id` (`parent_id`)
) comment = '角色';

-- 用户
create table `uc_user`
(
    `id`          bigint unsigned primary key auto_increment,
    `username`    varchar(64)  not null default '' comment '用户名',
    `password`    varchar(128) not null default '' comment '加密密码',
    `nick_name`   varchar(128) not null default '' comment '昵称',
    `gender`      varchar(8)   not null default 'OTHER' comment '性别：FEMALE / MALE / OTHER',
    `avatar`      varchar(256) not null default '' comment '头像',
    `email`       varchar(128) not null default '' comment '邮箱（@EncryptField 加密存储，列长已按密文预留）',
    `phone`       varchar(64)  not null default '' comment '手机号（@EncryptField 加密存储，列长已按密文预留）',
    `app_id`      bigint unsigned not null default 0 comment '所属应用ID，一个用户在一个应用下唯一',
    `org_id`      bigint unsigned not null default 0 comment '所属部门ID',
    `post_ids`    json null comment '岗位ID列表',
    `status`      varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建者id',
    `creator`     varchar(64)  not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_user_app_username` (`username`, `app_id`, `tenant_id`)
) comment = '用户';

-- 应用：一个用户在一个应用下唯一（用户表 app_id 指向本表 id）
create table `uc_app`
(
    `id`                bigint unsigned primary key auto_increment,
    `code`              varchar(64)  not null default '' comment '应用编码(登录参数 appCode)',
    `name`              varchar(128) not null default '' comment '应用名称',
    `app_secret`        varchar(64)  not null default '' comment '应用密钥',
    `allow_login_types` json null comment '允许登录方式，为空不限制',
    `access_token_ttl`  int null comment 'accessToken有效期(秒)，为空使用全局默认',
    `refresh_token_ttl` int null comment 'refreshToken有效期(秒)，为空使用全局默认',
    `status`            varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`         bigint not null default 0 comment '租户',

    `feature`           bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`               json null comment '额外信息, 使用json便于查询',
    `creator_id`        bigint       not null comment '创建者id',
    `creator`           varchar(64)  not null comment '创建者',
    `create_time`       datetime(3)         not null default current_timestamp(3),
    `modifier_id`       bigint null comment '更新者id',
    `modifier`          varchar(64) null comment '更新者',
    `modify_time`       datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_app_code` (`code`)
) comment = '应用';

-- 应用发布项：同一应用不同平台(OS)的配置与版本
create table `uc_app_item`
(
    `id`                    bigint unsigned primary key auto_increment,
    `app_id`                bigint unsigned not null default 0 comment '所属应用ID',
    `os`                    varchar(16) not null default '' comment '平台/OS：ANDROID / IOS / WEB / API / HARMONYOS / WX_MINI_PROGRAM',
    `config`                json null comment '平台配置(下载地址/包名等键值对)',
    `latest_version`        varchar(64) not null default '' comment '最新版本',
    `min_supported_version` varchar(64) not null default '' comment '最小可用版本',
    `status`                varchar(16) not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`             bigint not null default 0 comment '租户',

    `feature`               bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`                   json null comment '额外信息, 使用json便于查询',
    `creator_id`            bigint      not null comment '创建者id',
    `creator`               varchar(64) not null comment '创建者',
    `create_time`           datetime(3)         not null default current_timestamp(3),
    `modifier_id`           bigint null comment '更新者id',
    `modifier`              varchar(64) null comment '更新者',
    `modify_time`           datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_app_item_app_os` (`app_id`, `os`),
    KEY                     `idx_uc_app_item_app_id` (`app_id`)
) comment = '应用发布项';

-- 角色资源
create table `uc_role_resource`
(
    `id`          bigint unsigned primary key auto_increment,
    `role_id`     bigint unsigned not null default 0 comment '角色ID',
    `resource_id` bigint unsigned not null default 0 comment '资源ID',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint      not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    UNIQUE KEY `uk_uc_role_resource` (`role_id`, `resource_id`),
    KEY           `idx_uc_role_resource_resource_id` (`resource_id`)
) comment = '角色资源关联';

-- 用户角色
create table `uc_user_role`
(
    `id`          bigint unsigned primary key auto_increment,
    `user_id`     bigint unsigned not null default 0 comment '用户ID',
    `role_id`     bigint unsigned not null default 0 comment '角色ID',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint      not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    UNIQUE KEY `uk_uc_user_role` (`user_id`, `role_id`),
    KEY           `idx_uc_user_role_role_id` (`role_id`)
) comment = '用户角色关联';

-- 用户资料（同一用户同一类型仅一条）
create table `uc_user_profile`
(
    `id`            bigint unsigned primary key auto_increment,
    `user_id`       bigint unsigned not null default 0 comment '用户ID',
    `profile_type`  varchar(32) not null default '' comment '资料类型：REAL_NAME实名 / WEI_XIN微信 / FEI_SHU飞书',
    `profile_value` json null comment '资料内容',
    `status`        varchar(16) not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`     bigint not null default 0 comment '租户',

    `feature`       bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`           json null comment '额外信息, 使用json便于查询',
    `creator_id`    bigint      not null comment '创建者id',
    `creator`       varchar(64) not null comment '创建者',
    `create_time`   datetime(3)         not null default current_timestamp(3),
    `modifier_id`   bigint null comment '更新者id',
    `modifier`      varchar(64) null comment '更新者',
    `modify_time`   datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_uc_user_profile` (`user_id`, `profile_type`)
) comment = '用户资料';

-- 用户登录会话（一次登录一条，刷新token沿用原记录并累计刷新信息）
create table `uc_user_session`
(
    `id`                  bigint unsigned primary key auto_increment,
    `app_id`              bigint unsigned not null default 0 comment '所属应用ID',
    `app_name`            varchar(128) not null default '' comment '应用名称',
    `user_id`             bigint unsigned not null default 0 comment '用户ID',
    `username`            varchar(64)  not null default '' comment '用户名',
    `status`              varchar(16)  not null default 'LOGGED_IN' comment '会话状态：LOGGED_IN / LOGGED_OUT',
    `login_type`          varchar(32)  not null default '' comment '登录方式：USERNAME_PASSWORD / PHONE_SMS / REFRESH_TOKEN',
    `login_ip`            varchar(64)  not null default '' comment '登录IP',
    `login_os`            varchar(32)  not null default '' comment '登录平台：ANDROID / IOS / WEB / API / HARMONYOS / WX_MINI_PROGRAM',
    `login_version`       varchar(64)  not null default '' comment '登录版本',
    `login_fingerprint`   varchar(64)  not null default '' comment '设备指纹',
    `login_time`          datetime(3)  null comment '登录时间',
    `refresh_times`       int          not null default 0 comment '刷新次数',
    `refresh_ip`          varchar(64)  not null default '' comment '最近一次刷新IP',
    `refresh_os`          varchar(32)  not null default '' comment '最近一次刷新平台',
    `refresh_version`     varchar(64)  not null default '' comment '最近一次刷新版本',
    `refresh_fingerprint` varchar(64)  not null default '' comment '最近一次刷新设备指纹',
    `refresh_time`        datetime(3)  null comment '最近一次刷新时间',
    `logout_time`         datetime(3)  null comment '退出时间',

    `tenant_id`           bigint not null default 0 comment '租户',

    `feature`             bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`                 json null comment '额外信息, 使用json便于查询',
    `creator_id`          bigint       not null comment '创建者id',
    `creator`             varchar(64)  not null comment '创建者',
    `create_time`         datetime(3)         not null default current_timestamp(3),
    `modifier_id`         bigint null comment '更新者id',
    `modifier`            varchar(64) null comment '更新者',
    `modify_time`         datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    KEY                   `idx_uc_user_session_user_id` (`user_id`),
    KEY                   `idx_uc_user_session_app_id` (`app_id`),
    KEY                   `idx_uc_user_session_status` (`status`)
) comment = '用户登录会话';

-- 用户协议：一个版本一条记录，同一 code 下保留历史版本（旧版本停用后新增新版本）
-- feature 位：bit0=FORCE_SIGN(强制签署)，bit1=REQUIRE_LOGIN(要求登录)
create table `uc_agreement`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null default '' comment '协议编码：同一类协议共用，如 USER / PRIVACY',
    `name`          varchar(128)  not null default '' comment '协议名称',
    `content`       longtext      null comment '协议内容（富文本 HTML）',
    `version`       varchar(32)   not null default '' comment '协议版本，如 1.0.0',
    `scene`         varchar(32)   null comment '适用场景：LOGIN / REGISTER；为空表示所有场景通用',
    `app_ids`       json          null comment '适用应用ID列表(uc_app.id)，为空/空数组表示全部应用',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`     bigint        not null default 0 comment '租户',

    `feature`       bigint unsigned not null default 0 comment '特性标识：bit0=强制签署，bit1=要求登录',
    `ext`           json null comment '额外信息, 使用json便于查询',
    `creator_id`    bigint       not null comment '创建者id',
    `creator`       varchar(64)  not null comment '创建者',
    `create_time`   datetime(3)         not null default current_timestamp(3),
    `modifier_id`   bigint null comment '更新者id',
    `modifier`      varchar(64) null comment '更新者',
    `modify_time`   datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uc_agreement_code_version` (`code`, `version`, `tenant_id`),
    KEY             `idx_uc_agreement_status` (`status`)
) comment = '用户协议';

-- 用户协议签署记录：append-only，签署后不修改；签署时间用 create_time
-- 可见性由 uc_agreement.tenant_id 间接隔离，故不建 tenant_id / modifier* 列
create table `uc_agreement_sign_record`
(
    `id`                bigint unsigned primary key auto_increment,
    `agreement_id`      bigint unsigned not null default 0 comment '协议ID（具体版本记录，编码/名称/版本从协议表获取）',
    `user_id`           bigint unsigned null comment '签署用户ID，匿名签署为 null',
    `username`          varchar(64)  not null default '' comment '签署用户名（冗余快照），匿名签署为空串',
    `sign_ip`           varchar(64)  not null default '' comment '签署IP',
    `sign_os`           varchar(32)  not null default '' comment '签署平台：ANDROID / IOS / WEB / API / HARMONYOS / WX_MINI_PROGRAM',
    `sign_version`      varchar(64)  not null default '' comment '客户端版本',
    `sign_fingerprint`  varchar(64)  not null default '' comment '设备指纹（匿名签署的幂等标识）',

    `feature`           bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`               json null comment '额外信息, 使用json便于查询',
    `creator_id`        bigint       not null default 0 comment '创建者id，匿名签署为 0',
    `creator`           varchar(64)  not null default '' comment '创建者',
    `create_time`       datetime(3)  not null default current_timestamp(3),
    UNIQUE KEY `uk_uc_agreement_sign_record_user` (`user_id`, `agreement_id`),
    KEY                 `idx_uc_agreement_sign_record_agreement_id` (`agreement_id`),
    KEY                 `idx_uc_agreement_sign_record_fingerprint` (`sign_fingerprint`)
) comment = '用户协议签署记录';
