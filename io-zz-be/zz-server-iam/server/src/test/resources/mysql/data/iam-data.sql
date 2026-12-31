-- ============================================================================
-- IAM 模块初始化数据
-- 数据库：zz_iam   租户：1（系统租户 SYS）
-- 约定：所有初始化数据 tenant_id 均为 1；id 为固定值，禁止手动修改，避免与
--       线上/其它环境数据冲突；新增初始化数据请追加（保持 id 递增且不重复）。
-- id_path 规则：以分号包裹的祖先链 + 自身 id，如根节点 ";1;"、子节点 ";4;5;6;"。
-- ============================================================================

-- 系统租户
insert into `iam_tenant`
    (`address`, `code`, `contact`, `create_time`, `creator`, `creator_id`, `email`, `expire_time`, `ext`, `feature`, `id`, `modifier`, `modifier_id`, `modify_time`, `name`, `tenant_id`, `type`, `websites`)
values
    ('', 'SYS', '', '2026-09-01 02:24:29.431', 'system', 1, '', NULL, NULL, 0, 1, NULL, NULL, '2026-09-01 02:24:29.431', '系统租户', 1, 'SYS', NULL);

-- 应用（allow_login_types 为 JSON 数组，允许的登录方式）
insert into `iam_app`
    (`access_token_ttl`, `allow_login_types`, `app_secret`, `code`, `create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `modifier`, `modifier_id`, `modify_time`, `name`, `refresh_token_ttl`, `status`, `tenant_id`)
values
    (7200, '["USERNAME_PASSWORD","PHONE_SMS","EMAIL","REFRESH_TOKEN"]', '5f3b8c1a2e4d6f7098a1b2c3d4e5f6071', 'ops-console', '2026-09-03 08:56:02.923', 'system', 1, NULL, 0, 1, 'admin', 1, '2026-09-15 08:05:45.793', '内部运营平台', 604800, 'ENABLE', 1);

-- 应用发布项（WEB 端）
insert into `iam_app_item`
    (`app_id`, `config`, `create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `latest_version`, `min_supported_version`, `modifier`, `modifier_id`, `modify_time`, `os`, `status`, `tenant_id`)
values
    (1, '{}', '2026-09-03 08:56:02.965', 'system', 1, NULL, 0, 1, '1.0.0', '1.0.0', 'admin', 1, '2026-09-03 14:46:25.738', 'WEB', 'ENABLE', 1);

-- 组织已统一到主数据 md_org（HEAD / TEC / SALE / DEV，ID 1~4），本库仅保留角色 data_scope_org_ids 引用这些 ID。

-- 角色（BASIC 基础角色 / ADMIN 超级管理员）
insert into `iam_role`
    (`code`, `create_time`, `creator`, `creator_id`, `data_scope`, `data_scope_org_ids`, `ext`, `feature`, `id`, `id_path`, `modifier`, `modifier_id`, `modify_time`, `name`, `parent_id`, `priority`, `status`, `tenant_id`)
values
    ('BASIC', '2026-09-16 02:56:26.916', 'admin', 1, 'SELF', NULL, NULL, 0, 1, ';1;', 'admin', 1, '2026-09-16 03:09:28.011', '基础角色', NULL, 1, 'ENABLE', 1),
    ('ADMIN', '2026-09-01 02:24:29.552', 'system', 1, 'ALL', 1, NULL, 1, 2, ';1;2;', 'admin', 1, '2026-09-16 03:08:53.754', '超级管理员', 1, 1, 'ENABLE', 1);

-- 菜单 / 资源（M 目录 / C 菜单；id=97 报表中心为目录，其下挂报表/数据源/分类/数据集；id=102 发号器为目录；id=105 工单中心为目录；id=110 主数据为目录，其下挂行政区划；ADR-0005 将 region 从基础设施迁入主数据）
insert into `iam_resource`
    (`app_id`, `create_time`, `creator`, `creator_id`, `ext`, `feature`, `icon`, `id`, `id_path`, `modifier`, `modifier_id`, `modify_time`, `name`, `params`, `parent_id`, `path`, `permission`, `priority`, `resource_type`, `status`, `tenant_id`)
values
    (1, '2026-09-16 03:10:59.297', 'admin', 1, NULL, 0, 'lucide:layout-dashboard', 1, ';1;', 'admin', 1, '2026-09-16 03:10:59.297', 'Dashboard', NULL, NULL, '/dashboard', 'dashboard', 1, 'M', 'ENABLE', 1),
    (1, '2026-09-16 03:13:21.399', 'admin', 1, NULL, 0, 'lucide:chart-column-stacked', 2, ';1;2;', 'admin', 1, '2026-09-16 04:10:30.919', '分析页面', NULL, 1, '/dashboard/analytics', 'dashboard:analytics', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-16 03:15:22.828', 'admin', 1, NULL, 0, 'lucide:component', 3, ';1;3;', 'admin', 1, '2026-09-16 04:10:30.919', '工作台', NULL, 1, '/dashboard/workspace', 'dashboard:workspace', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-01 02:24:29.537', 'system', 1, NULL, 0, 'setting', 4, ';4;', NULL, NULL, '2026-09-16 04:10:30.919', '系统管理', NULL, NULL, '/system', 'system', 2, 'M', 'ENABLE', 1),
    (1, '2026-09-01 02:24:29.537', 'system', 1, NULL, 0, 'lucide:users', 5, ';4;5;', 'admin', 1, '2026-09-16 04:10:30.919', 'IAM', NULL, 4, '/system/iam', 'system:iam', 1, 'M', 'ENABLE', 1),
    (1, '2026-09-01 02:24:29.537', 'system', 1, NULL, 0, 'user', 6, ';4;5;6;', 'admin', 1, '2026-09-16 04:10:30.919', '用户管理', NULL, 5, '/system/iam/account', 'system:iam:account', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-01 02:24:29.537', 'system', 1, NULL, 0, 'role', 7, ';4;5;7;', NULL, NULL, '2026-09-16 04:10:30.919', '角色管理', NULL, 5, '/system/iam/role', 'system:iam:role', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-01 02:24:29.537', 'system', 1, NULL, 0, 'lucide:airplay', 8, ';4;5;8;', 'admin', 1, '2026-09-16 04:10:30.919', '菜单管理', NULL, 5, '/system/iam/resource', 'system:iam:resource', 3, 'C', 'ENABLE', 1),
    (1, '2026-09-01 02:24:29.537', 'system', 1, NULL, 0, 'org', 9, ';4;5;9;', NULL, NULL, '2026-09-16 04:10:30.919', '组织管理', NULL, 5, '/system/iam/org', 'system:iam:org', 4, 'C', 'ENABLE', 1),
    (1, '2026-09-01 02:24:29.537', 'system', 1, NULL, 0, 'lucide:monitor', 11, ';4;5;11;', 'admin', 1, '2026-09-16 04:10:30.919', '应用管理', NULL, 5, '/system/iam/app', 'system:iam:app', 6, 'C', 'ENABLE', 1),
    (1, '2026-09-04 23:05:07.796', 'admin', 1, NULL, 0, 'lucide:logs', 12, ';4;12;', 'admin', 1, '2026-09-16 04:10:30.919', '系统运营', NULL, 4, '/system/op', 'system:op', 2, 'M', 'ENABLE', 1),
    (1, '2026-09-07 15:44:07.774', 'admin', 1, NULL, 0, 'lucide:briefcase-medical', 13, ';4;12;13;', 'admin', 1, '2026-09-16 04:10:30.919', '字典', NULL, 12, '/system/infra/dict', 'system:infra:dict', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-07 03:57:27.752', 'admin', 1, NULL, 0, 'lucide:sticky-note', 14, ';4;12;14;', 'admin', 1, '2026-09-16 04:10:30.919', '公告', NULL, 12, '/system/infra/announce', 'system:infra:announce', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-08 08:32:53.562', 'admin', 1, NULL, 0, 'lucide:message-circle', 15, ';4;12;15;', 'admin', 1, '2026-09-16 04:10:30.919', '消息', NULL, 12, '/system/infra/mcs/msg', 'system:infra:mcs:msg', 3, 'C', 'ENABLE', 1),
    (1, '2026-09-04 23:06:47.002', 'admin', 1, NULL, 0, 'lucide:log-in', 16, ';4;12;16;', 'admin', 1, '2026-09-16 04:10:30.919', '登录日志', NULL, 12, '/system/iam/account-session', 'system:iam:account-session', 4, 'C', 'ENABLE', 1),
    (1, '2026-09-06 02:29:47.350', 'admin', 1, NULL, 0, 'lucide:logs', 17, ';4;12;17;', 'admin', 1, '2026-09-16 04:10:30.919', '操作日志', NULL, 12, '/system/infra/oplog', 'system:infra:oplog', 5, 'C', 'ENABLE', 1),
    (1, '2026-09-10 05:06:50.320', 'admin', 1, NULL, 0, 'lucide:file-terminal', 18, ';4;12;18;', 'admin', 1, '2026-09-16 04:10:30.919', '任务日志', NULL, 12, '/system/infra/job-log', 'system:infra:job-log', 6, 'C', 'ENABLE', 1),
    (1, '2026-09-05 01:57:40.923', 'admin', 1, NULL, 0, 'lucide:settings-2', 19, ';4;19;', 'admin', 1, '2026-09-16 04:10:30.919', '基础设施', NULL, 4, '/system/infra', 'system:infra', 3, 'M', 'ENABLE', 1),
    (1, '2026-09-06 08:55:48.235', 'admin', 1, NULL, 0, 'lucide:database-plus', 20, ';4;19;20;', 'admin', 1, '2026-09-16 04:10:30.919', '系统参数', NULL, 19, '/system/infra/config', 'system:infra:config', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-05 01:59:13.561', 'admin', 1, NULL, 0, 'lucide:paint-bucket', 21, ';4;19;21;', 'admin', 1, '2026-09-05 08:02:54.130', 'OSS', NULL, 19, '/system/infra/oss', 'system:infra:oss', 2, 'M', 'ENABLE', 1),
    (1, '2026-09-05 02:00:07.455', 'admin', 1, NULL, 0, 'lucide:app-window-mac', 22, ';4;19;21;22;', 'admin', 1, '2026-09-16 04:10:30.919', '供应商', NULL, 21, '/system/infra/oss/provider', 'system:infra:oss:provider', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-05 02:14:47.691', 'admin', 1, NULL, 0, 'lucide:file', 23, ';4;19;21;23;', 'admin', 1, '2026-09-16 04:10:30.919', '文件', NULL, 21, '/system/infra/oss/file', 'system:infra:oss:file', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-05 08:02:14.565', 'admin', 1, NULL, 0, 'lucide:smartphone', 24, ';4;19;24;', 'admin', 1, '2026-09-05 08:03:28.591', 'SMS', NULL, 19, '/system/infra/sms', 'system:infra:sms', 3, 'M', 'ENABLE', 1),
    (1, '2026-09-05 08:04:13.803', 'admin', 1, NULL, 0, 'lucide:cloud', 25, ';4;19;24;25;', 'admin', 1, '2026-09-16 04:10:30.919', '供应商', NULL, 24, '/system/infra/sms/provider', 'system:infra:sms:provider', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-05 08:05:04.612', 'admin', 1, NULL, 0, 'lucide:layout-template', 26, ';4;19;24;26;', 'admin', 1, '2026-09-16 04:10:30.919', '模版', NULL, 24, '/system/infra/sms/template', 'system:infra:sms:template', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-05 08:06:22.751', 'admin', 1, NULL, 0, 'lucide:tablet-smartphone', 27, ';4;19;24;27;', 'admin', 1, '2026-09-16 04:10:30.919', '短信记录', NULL, 24, '/system/infra/sms/msg', 'system:infra:sms:msg', 3, 'C', 'ENABLE', 1),
    (1, '2026-09-05 06:17:13.485', 'admin', 1, NULL, 0, 'lucide:mail', 28, ';4;19;28;', 'admin', 1, '2026-09-05 08:02:48.477', 'Email', NULL, 19, '/system/infra/email', 'system:infra:email', 4, 'M', 'ENABLE', 1),
    (1, '2026-09-05 06:18:11.235', 'admin', 1, NULL, 0, 'lucide:mailbox', 29, ';4;19;28;29;', 'admin', 1, '2026-09-16 04:10:30.919', '供应商', NULL, 28, '/system/infra/email/provider', 'system:infra:email:provider', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-05 06:19:13.790', 'admin', 1, NULL, 0, 'lucide:voicemail', 30, ';4;19;28;30;', 'admin', 1, '2026-09-16 04:10:30.919', '邮件规则', NULL, 28, '/system/infra/email/rule', 'system:infra:email:rule', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-05 06:20:42.857', 'admin', 1, NULL, 0, 'lucide:mail-search', 31, ';4;19;28;31;', 'admin', 1, '2026-09-16 04:10:30.919', '发件记录', NULL, 28, '/system/infra/email/log', 'system:infra:email:log', 3, 'C', 'ENABLE', 1),
    (1, '2026-09-06 01:32:15.638', 'admin', 1, NULL, 0, 'lucide:picture-in-picture-2', 32, ';4;19;32;', 'admin', 1, '2026-09-16 04:10:30.919', '验证码', NULL, 19, '/system/infra/captch', 'system:infra:captch', 5, 'M', 'ENABLE', 1),
    (1, '2026-09-06 01:32:58.161', 'admin', 1, NULL, 0, 'lucide:ruler-dimension-line', 33, ';4;19;32;33;', 'admin', 1, '2026-09-16 04:10:30.919', '规则配置', NULL, 32, '/system/infra/captcha/rule', 'system:infra:captcha:rule', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-06 01:33:53.984', 'admin', 1, NULL, 0, 'lucide:rectangle-ellipsis', 34, ';4;19;32;34;', 'admin', 1, '2026-09-16 04:10:30.919', '验证记录', NULL, 32, '/system/infra/captcha/record', 'system:infra:captcha:record', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-08 08:31:21.974', 'admin', 1, NULL, 0, 'lucide:bot-message-square', 35, ';4;19;35;', 'admin', 1, '2026-09-16 04:10:30.919', '消息中心', NULL, 19, '/system/infra/mcs', 'system:infra:mcs', 6, 'M', 'ENABLE', 1),
    (1, '2026-09-08 08:32:04.743', 'admin', 1, NULL, 0, 'lucide:message-square-code', 36, ';4;19;35;36;', 'admin', 1, '2026-09-16 04:10:30.919', '消息规则', NULL, 35, '/system/infra/mcs/rule', 'system:infra:mcs:rule', 1, 'C', 'ENABLE', 1),
    (1, '2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:earth', 37, ';111;37;', 'admin', 1, '2026-11-18 00:00:00.000', '行政区划', NULL, 111, '/mdm/region', 'mdm:region', 5, 'C', 'ENABLE', 1),
    (1, '2026-09-10 15:35:29.615', 'admin', 1, NULL, 0, 'lucide:bot', 38, ';38;', 'admin', 1, '2026-09-10 15:35:29.615', 'Ai', NULL, NULL, '/agent', 'agent', 3, 'M', 'ENABLE', 1),
    (1, '2026-09-10 15:36:56.124', 'admin', 1, NULL, 0, 'lucide:panel-bottom-dashed', 39, ';38;39;', 'admin', 1, '2026-09-19 09:23:13.499', '供应商', NULL, 38, '/agent/model/vendor', 'agent:model:vendor', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-11 03:11:51.345', 'admin', 1, NULL, 0, 'lucide:robot-arm', 40, ';38;40;', 'admin', 1, '2026-09-22 06:32:20.565', 'MCP', NULL, 38, '/agent/mcp/server', 'agent:mcp:server', 3, 'C', 'ENABLE', 1),
    (1, '2026-09-11 14:43:23.423', 'admin', 1, NULL, 0, 'lucide:align-center-horizontal', 41, ';38;41;', 'admin', 1, '2026-09-22 06:32:31.296', 'Skill', NULL, 38, '/agent/skill', 'agent:skill', 5, 'C', 'ENABLE', 1),
    (1, '2026-09-12 03:00:53.149', 'admin', 1, NULL, 0, 'lucide:toolbox', 42, ';38;42;', 'admin', 1, '2026-09-22 06:32:26.905', 'Tools', NULL, 38, '/agent/tool', 'agent:tool', 4, 'C', 'ENABLE', 1),
    (1, '2026-09-12 11:40:34.985', 'admin', 1, NULL, 0, 'lucide:brain-circuit', 43, ';38;43;', 'admin', 1, '2026-09-22 06:33:00.480', 'Agent', NULL, 38, '/agent/agent/dsl', 'agent:agent:dsl', 7, 'C', 'ENABLE', 1),
    (1, '2026-09-17 03:23:43.533', 'admin', 1, NULL, 0, 'lucide:unlink-2', 44, ';4;19;44;', 'admin', 1, '2026-09-17 03:23:43.533', '短链', NULL, 19, '/system/infra/short-url', '', 1, 'M', 'ENABLE', 1),
    (1, '2026-09-17 03:54:45.784', 'admin', 1, NULL, 0, 'lucide:link-2', 45, ';4;19;44;45;', 'admin', 1, '2026-09-17 03:54:45.784', '规则', NULL, 44, '/system/infra/short-url/rule', 'system:infra:short-url:rule', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-17 03:55:16.977', 'admin', 1, NULL, 0, 'lucide:link', 46, ';4;19;44;46;', 'admin', 1, '2026-09-17 03:55:16.977', '短链记录', NULL, 44, '/system/infra/short-url/url', 'system:infra:short-url:url', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-18 10:27:56.315', 'admin', 1, NULL, 0, 'lucide:download', 47, ';4;12;47;', 'admin', 1, '2026-09-18 10:27:56.315', '下载中心', NULL, 12, '/system/infra/dts-task', 'system:infra:dts-task', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-19 09:26:27.913', 'admin', 1, NULL, 0, 'lucide:cloud-sync', 48, ';38;48;', 'admin', 1, '2026-09-22 06:32:10.975', 'Model', NULL, 38, '/agent/model/credential', 'agent:model:credential', 2, 'C', 'ENABLE', 1),
    (1, '2026-09-22 06:33:48.290', 'admin', 1, NULL, 0, 'lucide:book-open-text', 49, ';38;49;', 'admin', 1, '2026-09-22 06:47:28.463', 'Rag', NULL, 38, '/agent/rag', '', 7, 'M', 'ENABLE', 1),
    (1, '2026-09-22 06:54:59.946', 'admin', 1, NULL, 0, 'lucide:database-search', 50, ';38;49;50;', 'admin', 1, '2026-09-22 06:54:59.946', 'DataSource', NULL, 49, '/agent/rag/data-source', 'agent:rag:data-source', 1, 'C', 'ENABLE', 1),
    (1, '2026-09-22 06:55:32.482', 'admin', 1, NULL, 0, 'lucide:notebook-pen', 51, ';38;49;51;', 'admin', 1, '2026-09-22 06:56:49.434', 'knowledge', NULL, 49, '/agent/rag/knowledge', 'agent:rag:knowledge', 2, 'C', 'ENABLE', 1),
    (1, '2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:chart-no-axes-combined', 97, ';97;', 'admin', 1, '2026-10-25 00:00:00.000', '报表中心', NULL, NULL, '/report', 'report', 6, 'M', 'ENABLE', 1),
    (1, '2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:wand-sparkles', 98, ';97;98;', 'admin', 1, '2026-10-25 00:00:00.000', '报表设计器', NULL, 97, '/report/designer', 'report:designer', 4, 'C', 'ENABLE', 1),
    (1, '2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:database', 99, ';97;99;', 'admin', 1, '2026-10-25 00:00:00.000', '数据源', NULL, 97, '/report/datasource', 'report:datasource', 1, 'C', 'ENABLE', 1),
    (1, '2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:folder-tree', 100, ';97;100;', 'admin', 1, '2026-10-25 00:00:00.000', '报表分类', NULL, 97, '/report/category', 'report:category', 3, 'C', 'ENABLE', 1),
    (1, '2026-11-11 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:database-zap', 101, ';97;101;', 'admin', 1, '2026-11-11 00:00:00.000', '数据集', NULL, 97, '/report/dataset', 'report:dataset', 2, 'C', 'ENABLE', 1),
    (1, '2026-11-12 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:hash', 102, ';4;19;102;', 'admin', 1, '2026-11-12 00:00:00.000', '发号器', NULL, 19, '/system/infra/seqno', 'system:infra:seqno', 8, 'M', 'ENABLE', 1),
    (1, '2026-11-12 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:list-ordered', 103, ';4;19;102;103;', 'admin', 1, '2026-11-12 00:00:00.000', '发号场景', NULL, 102, '/system/infra/seqno/scene', 'system:infra:seqno:scene', 1, 'C', 'ENABLE', 1),
    (1, '2026-11-12 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:play', 104, ';4;19;102;104;', 'admin', 1, '2026-11-12 00:00:00.000', '取号调试', NULL, 102, '/system/infra/seqno/generate', 'system:infra:seqno:generate', 2, 'C', 'ENABLE', 1),
    -- 工单中心：path 与前端 views/ticket/** 目录严格对应（C 菜单 component 由 path 派生为 {path}/index）
    (1, '2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:ticket', 105, ';105;', 'admin', 1, '2026-11-17 00:00:00.000', '工单中心', NULL, NULL, '/ticket', 'ticket', 7, 'M', 'ENABLE', 1),
    (1, '2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:ticket', 106, ';105;106;', 'admin', 1, '2026-11-17 00:00:00.000', '工单列表', NULL, 105, '/ticket/ticket', 'ticket:ticket', 1, 'C', 'ENABLE', 1),
    (1, '2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:folder-tree', 107, ';105;107;', 'admin', 1, '2026-11-17 00:00:00.000', '工单分类', NULL, 105, '/ticket/category', 'ticket:category', 2, 'C', 'ENABLE', 1),
    (1, '2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:list-tree', 108, ';105;108;', 'admin', 1, '2026-11-17 00:00:00.000', '工单类型', NULL, 105, '/ticket/type', 'ticket:type', 3, 'C', 'ENABLE', 1),
    (1, '2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:timer', 109, ';105;109;', 'admin', 1, '2026-11-17 00:00:00.000', 'SLA配置', NULL, 105, '/ticket/sla-config', 'ticket:sla-config', 4, 'C', 'ENABLE', 1),
    -- 主数据（id 与现网一致；ADR-0005：region 从 /system/infra/region 迁入 /mdm/region；C 菜单 path 与后端包目录对齐：foundation / material / supplier / region；foundation 下「通用」目录收纳通用分类 / 属性，分类与属性页内按 type 切换物料 / 供应商域）
    (1, '2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:database', 111, ';111;', 'admin', 1, '2026-11-18 00:00:00.000', '主数据', NULL, NULL, '/mdm', 'mdm', 8, 'M', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:boxes', 120, ';111;120;', 'admin', 1, '2026-11-19 00:00:00.000', '通用', NULL, 111, '/mdm/foundation', 'mdm:foundation', 0, 'M', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:folder-tree', 113, ';111;120;113;', 'admin', 1, '2026-11-19 00:00:00.000', '分类', NULL, 120, '/mdm/foundation/category', 'mdm:foundation:category', 1, 'C', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:list-checks', 114, ';111;120;114;', 'admin', 1, '2026-11-19 00:00:00.000', '属性', NULL, 120, '/mdm/foundation/attr', 'mdm:foundation:attr', 2, 'C', 'ENABLE', 1),
    (1, '2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:package', 116, ';111;116;', 'admin', 1, '2026-11-18 00:00:00.000', '物料', NULL, 111, '/mdm/material-group', 'mdm:material-group', 1, 'M', 'ENABLE', 1),
    (1, '2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:package', 112, ';111;116;112;', 'admin', 1, '2026-11-18 00:00:00.000', '物料主档', NULL, 116, '/mdm/material/material', 'mdm:material:material', 1, 'C', 'ENABLE', 1),
    (1, '2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:ruler', 115, ';111;116;115;', 'admin', 1, '2026-11-18 00:00:00.000', '计量单位', NULL, 116, '/mdm/material/unit', 'mdm:material:unit', 4, 'C', 'ENABLE', 1),
    -- 供应商主数据（ADR-0006）：分组 + 供应商主档；分类改由「通用 > 分类」页按 type = SUPPLIER 维护
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:truck', 117, ';111;117;', 'admin', 1, '2026-11-19 00:00:00.000', '供应商', NULL, 111, '/mdm/supplier-group', 'mdm:supplier-group', 2, 'M', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:truck', 118, ';111;117;118;', 'admin', 1, '2026-11-19 00:00:00.000', '供应商主档', NULL, 117, '/mdm/supplier/supplier', 'mdm:supplier:supplier', 1, 'C', 'ENABLE', 1),
    -- 客户主数据（ADR-0007）：分组 + 客户主档；分类改由「通用 > 分类」页按 type = CUSTOMER 维护
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:users', 119, ';111;119;', 'admin', 1, '2026-11-19 00:00:00.000', '客户', NULL, 111, '/mdm/customer-group', 'mdm:customer-group', 3, 'M', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:contact', 121, ';111;119;121;', 'admin', 1, '2026-11-19 00:00:00.000', '客户主档', NULL, 119, '/mdm/customer/customer', 'mdm:customer:customer', 1, 'C', 'ENABLE', 1),
    -- 组织架构主数据：分组 + 组织主档 + 岗位主档；岗位分类由「通用 > 分类」页按 type = POST 维护
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:network', 122, ';111;122;', 'admin', 1, '2026-11-19 00:00:00.000', '组织架构', NULL, 111, '/mdm/org-group', 'mdm:org-group', 4, 'M', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:network', 123, ';111;122;123;', 'admin', 1, '2026-11-19 00:00:00.000', '组织主档', NULL, 122, '/mdm/org/org', 'mdm:org:org', 1, 'C', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:id-card', 124, ';111;122;124;', 'admin', 1, '2026-11-19 00:00:00.000', '岗位主档', NULL, 122, '/mdm/org/post', 'mdm:org:post', 2, 'C', 'ENABLE', 1),
    -- 人员主数据：独立分组 + 人员主档；基本信息暂不与 iam 账户打通
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:user-round', 125, ';111;125;', 'admin', 1, '2026-11-19 00:00:00.000', '人员', NULL, 111, '/mdm/person-group', 'mdm:person-group', 5, 'M', 'ENABLE', 1),
    (1, '2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:contact', 126, ';111;125;126;', 'admin', 1, '2026-11-19 00:00:00.000', '人员主档', NULL, 125, '/mdm/person/person', 'mdm:person:person', 1, 'C', 'ENABLE', 1),
    -- SKU 主数据：挂在「主数据 > 物料」分组下，path 与前端 views/mdm/material/sku 目录一致
    (1, '2026-11-23 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:barcode', 127, ';111;116;127;', 'admin', 1, '2026-11-23 00:00:00.000', 'SKU主档', NULL, 116, '/mdm/material/sku', 'mdm:material:sku', 2, 'C', 'ENABLE', 1),
    -- 品牌主档：物料与 SKU 共用，挂在「主数据 > 物料」分组下
    (1, '2026-11-23 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:award', 128, ';111;116;128;', 'admin', 1, '2026-11-23 00:00:00.000', '品牌主档', NULL, 116, '/mdm/material/brand', 'mdm:material:brand', 3, 'C', 'ENABLE', 1),
    -- 店铺主数据：分组 + 店铺维护；分类改由「通用 > 分类」页按 type = STORE 维护；id 175/176 避开本地库 WMS 占用的 129-166 与会员中心 167-174
    (1, '2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:store', 175, ';111;175;', 'admin', 1, '2026-11-26 00:00:00.000', '店铺', NULL, 111, '/mdm/store-group', 'mdm:store-group', 6, 'M', 'ENABLE', 1),
    (1, '2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:store', 176, ';111;175;176;', 'admin', 1, '2026-11-26 00:00:00.000', '店铺维护', NULL, 175, '/mdm/store/store', 'mdm:store:store', 1, 'C', 'ENABLE', 1),
    -- 合同主数据（ADR-0011）：分组 + 合同主档；id 177/178 避开本地库 WMS / 会员中心占用的 129-174
    (1, '2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:file-text', 177, ';111;177;', 'admin', 1, '2026-11-26 00:00:00.000', '合同', NULL, 111, '/mdm/contract-group', 'mdm:contract-group', 7, 'M', 'ENABLE', 1),
    (1, '2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:file-text', 178, ';111;177;178;', 'admin', 1, '2026-11-26 00:00:00.000', '合同主档', NULL, 177, '/mdm/contract/contract', 'mdm:contract:contract', 1, 'C', 'ENABLE', 1),
    -- 会员中心（member-server）：path 与前端 views/member/** 目录一致；id 167-174 避开本地库 WMS 占用的 129-166
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:users-round', 167, ';167;', 'admin', 1, '2026-11-25 00:00:00.000', '会员中心', NULL, NULL, '/member', 'member', 10, 'M', 'ENABLE', 1),
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:contact', 168, ';167;168;', 'admin', 1, '2026-11-25 00:00:00.000', '会员列表', NULL, 167, '/member/core', 'member:core', 1, 'C', 'ENABLE', 1),
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:folder-tree', 171, ';167;171;', 'admin', 1, '2026-11-25 00:00:00.000', '会员分类', NULL, 167, '/member/core/category', 'member:core:category', 2, 'C', 'ENABLE', 1),
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:coins', 169, ';167;169;', 'admin', 1, '2026-11-25 00:00:00.000', '积分规则', NULL, 167, '/member/point-rule', 'member:point-rule', 3, 'C', 'ENABLE', 1),
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:gift', 170, ';167;170;', 'admin', 1, '2026-11-25 00:00:00.000', '权益规则', NULL, 167, '/member/benefit-rule', 'member:benefit-rule', 4, 'C', 'ENABLE', 1),
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:badge-check', 174, ';167;174;', 'admin', 1, '2026-11-25 00:00:00.000', '权益', NULL, 167, '/member/benefit', 'member:benefit', 5, 'C', 'ENABLE', 1),
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:ticket-percent', 172, ';167;172;', 'admin', 1, '2026-11-25 00:00:00.000', '优惠券模板', NULL, 167, '/member/coupon-template', 'member:coupon-template', 6, 'C', 'ENABLE', 1),
    (1, '2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 'lucide:ticket', 173, ';167;173;', 'admin', 1, '2026-11-25 00:00:00.000', '会员优惠券', NULL, 167, '/member/coupon', 'member:coupon', 7, 'C', 'ENABLE', 1);

-- 角色-资源授权
-- BASIC（基础角色）：仅 Dashboard 工作台相关 3 个菜单
insert into `iam_role_resource`
    (`create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `resource_id`, `role_id`, `tenant_id`)
values
    ('2026-09-16 03:15:33.137', 'admin', 1, NULL, 0, 1, 1, 1, 1),
    ('2026-09-16 03:15:33.139', 'admin', 1, NULL, 0, 2, 2, 1, 1),
    ('2026-09-16 03:15:33.139', 'admin', 1, NULL, 0, 3, 3, 1, 1);

-- ADMIN（超级管理员）：除 Dashboard 工作台 3 项外的全部管理菜单（含 Agent / 基础设施）
insert into `iam_role_resource`
    (`create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `resource_id`, `role_id`, `tenant_id`)
values
    ('2026-09-22 06:56:22.658', 'admin', 1, NULL, 0, 810, 39, 2, 1),
    ('2026-09-22 06:56:22.659', 'admin', 1, NULL, 0, 811, 48, 2, 1),
    ('2026-09-22 06:56:22.659', 'admin', 1, NULL, 0, 812, 40, 2, 1),
    ('2026-09-22 06:56:22.659', 'admin', 1, NULL, 0, 813, 42, 2, 1),
    ('2026-09-22 06:56:22.659', 'admin', 1, NULL, 0, 814, 41, 2, 1),
    ('2026-09-22 06:56:22.660', 'admin', 1, NULL, 0, 815, 43, 2, 1),
    ('2026-09-22 06:56:22.660', 'admin', 1, NULL, 0, 816, 13, 2, 1),
    ('2026-09-22 06:56:22.660', 'admin', 1, NULL, 0, 817, 14, 2, 1),
    ('2026-09-22 06:56:22.660', 'admin', 1, NULL, 0, 818, 15, 2, 1),
    ('2026-09-22 06:56:22.660', 'admin', 1, NULL, 0, 819, 16, 2, 1),
    ('2026-09-22 06:56:22.661', 'admin', 1, NULL, 0, 820, 17, 2, 1),
    ('2026-09-22 06:56:22.661', 'admin', 1, NULL, 0, 821, 18, 2, 1),
    ('2026-09-22 06:56:22.661', 'admin', 1, NULL, 0, 822, 47, 2, 1),
    ('2026-09-22 06:56:22.661', 'admin', 1, NULL, 0, 823, 12, 2, 1),
    ('2026-09-22 06:56:22.661', 'admin', 1, NULL, 0, 824, 20, 2, 1),
    ('2026-09-22 06:56:22.661', 'admin', 1, NULL, 0, 825, 22, 2, 1),
    ('2026-09-22 06:56:22.662', 'admin', 1, NULL, 0, 826, 23, 2, 1),
    ('2026-09-22 06:56:22.662', 'admin', 1, NULL, 0, 827, 21, 2, 1),
    ('2026-09-22 06:56:22.662', 'admin', 1, NULL, 0, 828, 25, 2, 1),
    ('2026-09-22 06:56:22.662', 'admin', 1, NULL, 0, 829, 26, 2, 1),
    ('2026-09-22 06:56:22.663', 'admin', 1, NULL, 0, 830, 27, 2, 1),
    ('2026-09-22 06:56:22.663', 'admin', 1, NULL, 0, 831, 24, 2, 1),
    ('2026-09-22 06:56:22.663', 'admin', 1, NULL, 0, 832, 29, 2, 1),
    ('2026-09-22 06:56:22.663', 'admin', 1, NULL, 0, 833, 30, 2, 1),
    ('2026-09-22 06:56:22.663', 'admin', 1, NULL, 0, 834, 31, 2, 1),
    ('2026-09-22 06:56:22.663', 'admin', 1, NULL, 0, 835, 28, 2, 1),
    ('2026-09-22 06:56:22.664', 'admin', 1, NULL, 0, 836, 33, 2, 1),
    ('2026-09-22 06:56:22.664', 'admin', 1, NULL, 0, 837, 34, 2, 1),
    ('2026-09-22 06:56:22.664', 'admin', 1, NULL, 0, 838, 32, 2, 1),
    ('2026-09-22 06:56:22.664', 'admin', 1, NULL, 0, 839, 36, 2, 1),
    ('2026-09-22 06:56:22.664', 'admin', 1, NULL, 0, 840, 35, 2, 1),
    ('2026-09-22 06:56:22.665', 'admin', 1, NULL, 0, 841, 37, 2, 1),
    ('2026-09-22 06:56:22.665', 'admin', 1, NULL, 0, 842, 45, 2, 1),
    ('2026-09-22 06:56:22.665', 'admin', 1, NULL, 0, 843, 46, 2, 1),
    ('2026-09-22 06:56:22.665', 'admin', 1, NULL, 0, 844, 44, 2, 1),
    ('2026-09-22 06:56:22.665', 'admin', 1, NULL, 0, 845, 19, 2, 1),
    ('2026-09-22 06:56:22.666', 'admin', 1, NULL, 0, 846, 10, 2, 1),
    ('2026-09-22 06:56:22.666', 'admin', 1, NULL, 0, 847, 11, 2, 1),
    ('2026-09-22 06:56:22.666', 'admin', 1, NULL, 0, 848, 6, 2, 1),
    ('2026-09-22 06:56:22.666', 'admin', 1, NULL, 0, 849, 7, 2, 1),
    ('2026-09-22 06:56:22.666', 'admin', 1, NULL, 0, 850, 8, 2, 1),
    ('2026-09-22 06:56:22.666', 'admin', 1, NULL, 0, 851, 9, 2, 1),
    ('2026-09-22 06:56:22.667', 'admin', 1, NULL, 0, 852, 5, 2, 1),
    ('2026-09-22 06:56:22.667', 'admin', 1, NULL, 0, 853, 4, 2, 1),
    ('2026-09-22 06:56:22.667', 'admin', 1, NULL, 0, 854, 50, 2, 1),
    ('2026-09-22 06:56:22.667', 'admin', 1, NULL, 0, 855, 51, 2, 1),
    ('2026-09-22 06:56:22.667', 'admin', 1, NULL, 0, 856, 49, 2, 1),
    ('2026-09-22 06:56:22.667', 'admin', 1, NULL, 0, 857, 38, 2, 1),
    ('2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 858, 97, 2, 1),
    ('2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 859, 98, 2, 1),
    ('2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 860, 99, 2, 1),
    ('2026-10-25 00:00:00.000', 'admin', 1, NULL, 0, 861, 100, 2, 1),
    ('2026-11-11 00:00:00.000', 'admin', 1, NULL, 0, 862, 101, 2, 1),
    -- 发号器：授权给 ADMIN（超级管理员）
    ('2026-11-12 00:00:00.000', 'admin', 1, NULL, 0, 863, 102, 2, 1),
    ('2026-11-12 00:00:00.000', 'admin', 1, NULL, 0, 864, 103, 2, 1),
    ('2026-11-12 00:00:00.000', 'admin', 1, NULL, 0, 865, 104, 2, 1),
    -- 工单中心：授权给 ADMIN（超级管理员）
    ('2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 866, 105, 2, 1),
    ('2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 867, 106, 2, 1),
    ('2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 868, 107, 2, 1),
    ('2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 869, 108, 2, 1),
    ('2026-11-17 00:00:00.000', 'admin', 1, NULL, 0, 870, 109, 2, 1),
    -- 主数据：授权给 ADMIN（超级管理员），含 ADR-0005 迁入的行政区划
    ('2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 871, 111, 2, 1),
    ('2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 872, 112, 2, 1),
    ('2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 873, 113, 2, 1),
    ('2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 874, 114, 2, 1),
    ('2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 875, 115, 2, 1),
    ('2026-11-18 00:00:00.000', 'admin', 1, NULL, 0, 876, 116, 2, 1),
    -- 通用分类 / 属性 与供应商主数据授权给 ADMIN
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 880, 120, 2, 1),
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 877, 117, 2, 1),
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 878, 118, 2, 1),
    -- 客户主数据授权给 ADMIN
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 881, 119, 2, 1),
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 882, 121, 2, 1),
    -- 人员主数据授权给 ADMIN
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 883, 125, 2, 1),
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 884, 126, 2, 1),
    -- 店铺主数据授权给 ADMIN（id 1910/1911 避开已占用的 885-1909）
    ('2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 1910, 175, 2, 1),
    ('2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 1911, 176, 2, 1),
    -- 合同主数据授权给 ADMIN
    ('2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 1912, 177, 2, 1),
    ('2026-11-26 00:00:00.000', 'admin', 1, NULL, 0, 1913, 178, 2, 1);

-- 账户（admin 超级管理员，密码已加密；人员信息由 md_person 提供）
insert into `iam_account`
    (`app_id`, `create_time`, `creator`, `creator_id`, `email`, `ext`, `feature`, `id`, `modifier`, `modifier_id`, `modify_time`, `password`, `domain_type`, `domain_id`, `phone`, `status`, `tenant_id`, `account_name`)
values
    (1, '2026-09-01 02:24:29.579', 'system', 1, '8A5bGUBirSocfbNS9eJimuJcGKqQOw1sZKeCRVa7/uUAodld', NULL, 0, 1, 'admin', 1, '2026-09-19 02:12:48.825', '$2a$10$FafnlXVflBThWOtJPFJX7.i9qffiQsnh9tbNzrYMcUa1BqpYyaOi2', 'EMPLOYEE', 1, '', 'ENABLE', 1, 'admin');

-- 账户-角色（admin 同时拥有 BASIC 与 ADMIN）
insert into `iam_account_role`
    (`create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `role_id`, `tenant_id`, `account_id`)
values
    ('2026-09-09 14:31:02.797', 'admin', 1, NULL, 0, 1, 1, 1, 1),
    ('2026-09-09 14:31:02.797', 'admin', 1, NULL, 0, 2, 2, 1, 1);

-- 组织架构菜单授权（ADMIN 角色）
insert into `iam_role_resource`
    (`create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `resource_id`, `role_id`, `tenant_id`)
values
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 883, 122, 2, 1),
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 884, 123, 2, 1),
    ('2026-11-19 00:00:00.000', 'admin', 1, NULL, 0, 885, 124, 2, 1);

-- SKU 主档菜单授权（ADMIN 角色）
insert into `iam_role_resource`
    (`create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `resource_id`, `role_id`, `tenant_id`)
values
    ('2026-11-23 00:00:00.000', 'admin', 1, NULL, 0, 886, 127, 2, 1);

-- 品牌主档菜单授权（ADMIN 角色）
insert into `iam_role_resource`
    (`create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `resource_id`, `role_id`, `tenant_id`)
values
    ('2026-11-23 00:00:00.000', 'admin', 1, NULL, 0, 887, 128, 2, 1);

-- 会员中心菜单授权（ADMIN 角色）
insert into `iam_role_resource`
    (`create_time`, `creator`, `creator_id`, `ext`, `feature`, `id`, `resource_id`, `role_id`, `tenant_id`)
values
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 888, 167, 2, 1),
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 889, 168, 2, 1),
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 890, 169, 2, 1),
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 891, 170, 2, 1),
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 892, 171, 2, 1),
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 893, 172, 2, 1),
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 894, 173, 2, 1),
    ('2026-11-25 00:00:00.000', 'admin', 1, NULL, 0, 895, 174, 2, 1);
