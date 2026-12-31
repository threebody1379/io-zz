-- 智能体：用户自定义工具（目前仅 HTTP）建表脚本
-- 导入前先声明连接字符集，否则客户端默认 latin1 会把中文注释写成乱码
SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;

-- 用户自定义工具
create table `tool`
(
    `id`            bigint unsigned primary key auto_increment,
    `name`          varchar(128) not null default '' comment '工具名，租户内按 (name, type) 唯一',
    `description`   varchar(2048) not null default '' comment '简介，列表页展示',
    `type`          varchar(16)  not null default 'HTTP' comment '工具类型：HTTP',

    `config`        json null comment '类型相关配置（JSON）。HTTP 类型存放 url / method / headers / body',
    `input_schema`  json null comment '入参 JSON Schema',
    `output_schema` json null comment '出参 JSON Schema',

    `status`        varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`     bigint not null default 0 comment '租户',

    `feature`       bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`           json null comment '额外信息, 使用json便于查询',
    `creator_id`    bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`       varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`   datetime(3)         not null default current_timestamp(3),
    `modifier_id`   bigint null comment '更新账号ID（iam_account.id）',
    `modifier`      varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`   datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `tool_unique` (`name`, `type`, `tenant_id`),
    KEY `idx_tool_tenant_type` (`tenant_id`, `type`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '用户自定义工具';
