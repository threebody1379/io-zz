-- 智能体：MCP 服务器 / MCP 工具 建表脚本
-- 导入前先声明连接字符集，否则客户端默认 latin1 会把中文注释写成乱码
SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;

-- MCP 服务器
create table `mcp_server`
(
    `id`                    bigint unsigned primary key auto_increment,
    `code`                  varchar(64)  not null default '' comment '服务器编码，租户内唯一',
    `name`                  varchar(128) not null default '' comment '服务器名称',
    `type`                  varchar(32)  not null default 'SSE' comment '传输方式：SSE / STREAMABLE_HTTP / STDIO',
    `url`                   varchar(2048) not null default '' comment '服务地址，可带路径与 ?token=；STDIO 类型为空',
    `command`               varchar(256) not null default '' comment 'STDIO 启动命令，如 npx、uvx',
    `args`                  varchar(2048) not null default '' comment 'STDIO 启动参数（JSON 数组）',
    `short_desc`            varchar(512) not null default '' comment '简介，列表页展示',
    `tools_count`           int          not null default 0 comment '已同步的能力数量（tools+prompts+resources）',
    `health_status`         varchar(16)  not null default 'UNKNOWN' comment '健康状态：UNKNOWN / ONLINE / OFFLINE',
    `heartbeat_time`        datetime(3)  null comment '最近一次心跳（健康检查）时间',
    `remark`                varchar(512) not null default '' comment '备注',
    `status`                varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`             bigint not null default 0 comment '租户',

    `feature`               bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`                   json null comment '额外信息, 使用json便于查询',
    `creator_id`            bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`               varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`           datetime(3)         not null default current_timestamp(3),
    `modifier_id`           bigint null comment '更新账号ID（iam_account.id）',
    `modifier`              varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`           datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `mcp_server_code` (`code`, `tenant_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = 'MCP服务器';

-- MCP 工具（工具 / 资源 / 提示词）
create table `mcp_tool`
(
    `id`            bigint unsigned primary key auto_increment,
    `mcp_server_id` bigint unsigned not null comment '所属 MCP 服务器 mcp_server.id',
    `type`          varchar(16)  not null default 'TOOLS' comment '能力类型：TOOLS / RESOURCES / PROMPT',
    -- 列名不要叫 function：MySQL 保留字
    `name`          varchar(128) not null default '' comment '能力名，对应 MCP 协议里的 name',
    `url`           varchar(2048) not null default '' comment '资源地址（RESOURCES 类型的 uri）',
    `title`         varchar(256) not null default '' comment '展示标题',
    `description`   varchar(2048) not null default '' comment '能力描述',
    `arguments`     json null comment '提示词入参列表（PROMPT 类型）',
    `input_schema`  json null comment '入参 JSON Schema（TOOLS 类型）',
    `output_schema` json null comment '出参 JSON Schema（TOOLS 类型）',
    `meta`          json null comment '元数据',
    `annotations`   json null comment '工具注解（只读/破坏性等提示）',
    `icons`         json null comment '图标地址列表',
    `remark`        varchar(512) not null default '' comment '备注',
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
    UNIQUE KEY `mcp_tool_unique` (`mcp_server_id`, `type`, `name`, `tenant_id`),
    KEY `idx_mcp_tool_server_id` (`mcp_server_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = 'MCP工具';
