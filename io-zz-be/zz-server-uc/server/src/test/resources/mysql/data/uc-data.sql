-- 统一用户中心 初始化数据脚本
-- 与 uc.sql（建表）配套，先执行 uc.sql 再执行本脚本
-- 内置账号（密码均为 admin123）：
--   admin    超级管理员（归属 console 应用）
--   zhangsan 普通用户-技术部
--   lisi     普通用户-销售部
--
-- 注意：密码为 bcrypt($2y$10$) 加密，不可明文修改；如需改密码，
--       用 `htpasswd -bnBC 10 "" <明文>` 生成后替换

-- ---------- 租户 ----------
insert into uc_tenant (id, code, name, type, contact, email, address, websites, expire_time,
                       tenant_id, feature, ext, creator_id, creator)
values (1, 'SYS', '系统租户', 'SYS', '', '', '', null, null,
        1, 0, null, 1, 'system');

-- ---------- 应用 ----------
insert into uc_app (id, code, name, app_secret, allow_login_types, access_token_ttl, refresh_token_ttl, status,
                    tenant_id, feature, ext, creator_id, creator)
values (1, 'console', '管理后台', '5f3b8c1a2e4d6f7098a1b2c3d4e5f6071',
        '["USERNAME_PASSWORD", "PHONE_SMS"]', 7200, 604800, 'ENABLE',
        1, 0, null, 1, 'system'),
       (2, 'web', 'Web站点', 'a9d2e4f6b8c0d1e2f30455667788990aa',
        '["USERNAME_PASSWORD"]', 7200, 604800, 'ENABLE',
        1, 0, null, 1, 'system');

-- ---------- 应用发布项 ----------
insert into uc_app_item (app_id, os, config, latest_version, min_supported_version, status,
                         tenant_id, feature, ext, creator_id, creator)
values (1, 'WEB', '{"homeUrl": "https://admin.example.com"}', '2.3.0', '1.0.0', 'ENABLE',
        1, 0, null, 1, 'system'),
       (2, 'WEB', '{"homeUrl": "https://www.example.com"}', '1.8.0', '1.0.0', 'ENABLE',
        1, 0, null, 1, 'system'),
       (2, 'ANDROID', '{"downloadUrl": "https://cdn.example.com/android/3.2.0.apk", "packageName": "com.example.app"}',
        '3.2.0', '2.5.0', 'ENABLE',
        1, 0, null, 1, 'system'),
       (2, 'IOS', '{"downloadUrl": "https://apps.apple.com/cn/app/example"}', '3.2.0', '2.5.0', 'ENABLE',
        1, 0, null, 1, 'system'),
       (2, 'WX_MINI_PROGRAM', '{"appId": "wx1234567890abcdef"}', '1.2.0', '1.0.0', 'ENABLE',
        1, 0, null, 1, 'system');

-- ---------- 组织部门 ----------
insert into uc_org (id, code, name, parent_id, id_path, priority, mobile, email, address,
                    tenant_id, feature, ext, creator_id, creator)
values (1, 'HEAD', '总公司', null, ';1;', 1, '', '', '',
        1, 0, null, 1, 'system'),
       (2, 'IT', '技术部', 1, ';1;2;', 1, '', '', '',
        1, 0, null, 1, 'system'),
       (3, 'SALE', '销售部', 1, ';1;3;', 2, '', '', '',
        1, 0, null, 1, 'system');

-- ---------- 岗位 ----------
insert into uc_post (id, code, name, priority, status,
                     tenant_id, feature, ext, creator_id, creator)
values (1, 'CTO', '技术总监', 1, 'ENABLE',
        1, 0, null, 1, 'system'),
       (2, 'DEV', '开发工程师', 2, 'ENABLE',
        1, 0, null, 1, 'system'),
       (3, 'SALES', '销售专员', 3, 'ENABLE',
        1, 0, null, 1, 'system');

-- ---------- 资源（管理后台 app_id=1） ----------
insert into uc_resource (id, name, parent_id, id_path, app_id, priority, icon, path, params, resource_type, permission,
                         tenant_id, feature, ext, creator_id, creator)
values (1, '系统管理', null, ';1;', 1, 1, 'setting', '/system', null, 'M', '',
        1, 0, null, 1, 'system'),
       (2, '用户管理', 1, ';1;2;', 1, 1, 'user', '/system/user', null, 'C', 'uc:user:list',
        1, 0, null, 1, 'system'),
       (3, '角色管理', 1, ';1;3;', 1, 2, 'role', '/system/role', null, 'C', 'uc:role:list',
        1, 0, null, 1, 'system'),
       (4, '应用管理', 1, ';1;4;', 1, 3, 'app', '/system/app', null, 'C', 'uc:app:list',
        1, 0, null, 1, 'system'),
       (5, '组织管理', 1, ';1;5;', 1, 4, 'org', '/system/org', null, 'C', 'uc:org:list',
        1, 0, null, 1, 'system'),
       (6, '岗位管理', 1, ';1;6;', 1, 5, 'post', '/system/post', null, 'C', 'uc:post:list',
        1, 0, null, 1, 'system');

-- ---------- 角色 ----------
insert into uc_role (id, parent_id, id_path, name, code, priority, status, data_scope, data_scope_org_ids,
                     tenant_id, feature, ext, creator_id, creator)
values (1, null, '', '超级管理员', 'admin', 1, 'ENABLE', 'ALL', null,
        1, 0, null, 1, 'system'),
       (2, null, '', '普通用户', 'user', 2, 'ENABLE', 'ORG_AND_CHILD', null,
        1, 0, null, 1, 'system');

-- ---------- 用户（密码 admin123，均归属 console 应用） ----------
insert into uc_user (id, username, password, nick_name, gender, avatar, email, phone, app_id,
                     org_id, post_ids, status,
                     tenant_id, feature, ext, creator_id, creator)
values (1, 'admin', '$2y$10$ndL9nnKny2mWo6uTKviK3OQKSQOIMIik6SpKwGBf1LCB1jXxRXJzK',
        '管理员', 'MALE', '', 'admin@acme.com', '13800000000', 1,
        1, '[1]', 'ENABLE',
        1, 0, null, 1, 'system'),
       (2, 'zhangsan', '$2y$10$ndL9nnKny2mWo6uTKviK3OQKSQOIMIik6SpKwGBf1LCB1jXxRXJzK',
        '张三', 'MALE', '', 'zhangsan@acme.com', '13800000001', 1,
        2, '[2]', 'ENABLE',
        1, 0, null, 1, 'system'),
       (3, 'lisi', '$2y$10$ndL9nnKny2mWo6uTKviK3OQKSQOIMIik6SpKwGBf1LCB1jXxRXJzK',
        '李四', 'FEMALE', '', 'lisi@acme.com', '13800000002', 1,
        3, '[3]', 'ENABLE',
        1, 0, null, 1, 'system');

-- ---------- 角色资源：admin 全量，user 部分 ----------
insert into uc_role_resource (role_id, resource_id, tenant_id, feature, ext, creator_id, creator)
values (1, 1, 1, 0, null, 1, 'system'),
       (1, 2, 1, 0, null, 1, 'system'),
       (1, 3, 1, 0, null, 1, 'system'),
       (1, 4, 1, 0, null, 1, 'system'),
       (1, 5, 1, 0, null, 1, 'system'),
       (1, 6, 1, 0, null, 1, 'system'),
       (2, 1, 1, 0, null, 1, 'system'),
       (2, 2, 1, 0, null, 1, 'system'),
       (2, 3, 1, 0, null, 1, 'system');

-- ---------- 用户角色 ----------
insert into uc_user_role (user_id, role_id, tenant_id, feature, ext, creator_id, creator)
values (1, 1, 1, 0, null, 1, 'system'),
       (2, 2, 1, 0, null, 1, 'system'),
       (3, 2, 1, 0, null, 1, 'system');
