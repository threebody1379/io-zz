-- 智能体：大模型凭证/模型 建表脚本
-- 导入前先声明连接字符集，否则客户端默认 latin1 会把中文注释写成乱码
SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;

-- 大模型凭证
create table `model_credential`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)  not null default '' comment '凭证编码，租户内唯一',
    `name`          varchar(128) not null default '' comment '凭证名称',
    `vendor_id`     bigint unsigned not null default 0 comment '所属厂商 model_vendor.id',
    `remark`        varchar(512) not null default '' comment '备注',
    `api_key`       varchar(256) not null default '' comment 'API Key（加密存储，@EncryptField）',
    `status`        varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`     bigint not null default 0 comment '租户',

    `feature`       bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`           json null comment '额外信息',
    `creator_id`    bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`       varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`   datetime(3)         not null default current_timestamp(3),
    `modifier_id`   bigint null comment '更新账号ID（iam_account.id）',
    `modifier`      varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`   datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `model_credential_code` (`code`, `tenant_id`),
    KEY `idx_model_credential_vendor_id` (`vendor_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '大模型凭证';

-- 模型厂商（全系统共享，厂商编码全局唯一，不带租户）
create table `model_vendor`
(
    `id`             bigint unsigned primary key auto_increment,
    `code`           varchar(64)  not null default '' comment '厂商编码，全系统唯一',
    `name`           varchar(128) not null default '' comment '厂商名称',
    `protocol_type`  varchar(32)  not null default 'OPENAI' comment '对话协议类型：OPENAI / ANTHROPIC / DASHSCOPE',
    `base_url`       varchar(512) not null default '' comment '基础接口地址',
    `models_path`    varchar(512) not null default '' comment '模型列表路径',
    `chat_path`      varchar(512) not null default '' comment '对话路径',
    `embedding_path` varchar(512) not null default '' comment 'Embedding 路径',
    `website`        varchar(512) not null default '' comment '官网地址',
    `avatar`         varchar(512) not null default '' comment '头像地址',
    `status`         varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `feature`        bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`            json null comment '额外信息',
    `creator_id`     bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`        varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`    datetime(3)         not null default current_timestamp(3),
    `modifier_id`    bigint null comment '更新账号ID（iam_account.id）',
    `modifier`       varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`    datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `model_vendor_code` (`code`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '模型厂商';

-- 模型
create table `model`
(
    `id`                  bigint unsigned primary key auto_increment,
    `credential_id`         bigint unsigned not null comment '所属凭证 model_credential.id',
    `code`                varchar(64)  not null default '' comment '模型编码，如 qwen-plus',
    `name`                varchar(128) not null default '' comment '模型名称',
    `type`                varchar(16)  not null default 'CHAT' comment '模型类型：CHAT / EMBEDDING / IMAGE / AUDIO',
    `default_temperature` decimal(3, 2) null comment '默认温度',
    `default_top_p`       decimal(3, 2) null comment '默认 topP',
    `max_context_tokens`  int          null comment '最大上下文 token',
    `weight`              int          not null default 0 comment '权重，越大越优先',
    `status`              varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`           bigint not null default 0 comment '租户',

    `feature`             bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（TOOL_CALL_ENABLED / STREAM_ENABLED）',
    `ext`                 json null comment '额外信息',
    `creator_id`          bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`             varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`         datetime(3)         not null default current_timestamp(3),
    `modifier_id`         bigint null comment '更新账号ID（iam_account.id）',
    `modifier`            varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`         datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `model_code` (`credential_id`, `code`, `tenant_id`),
    KEY `idx_model_credential_id` (`credential_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '模型';

-- 用户技能（保存用户上传的 skill）
create table `skill`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)  not null default '' comment '技能编码，租户内唯一',
    `name`        varchar(128) not null default '' comment '技能名称',
    `description` varchar(512) not null default '' comment '技能描述',
    `uri`         varchar(512) not null default '' comment '技能资源地址（上传后的存放路径/URL）',
    `filename`    varchar(255) not null default '' comment '上传时的原始文件名，下载时作为下载文件名',
    `status`      varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `context`     json null comment '技能上下文：对象数组，含 key/description/required/value，被 agent 绑定可由 agent_skill 覆盖',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息',
    `creator_id`  bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `skill_code` (`code`, `tenant_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '用户技能';

-- 技能-工具关联（子表，主表为 skill）
create table `skill_tool`
(
    `id`           bigint unsigned primary key auto_increment,
    `skill_id`     bigint unsigned not null comment '所属技能 skill.id',
    `type`         varchar(16)  not null default 'INNER' comment '工具来源：INNER=本地工具 / MCP=MCP工具 / TOOL=自定义工具',
    `tool_name`    varchar(256) not null default '' comment 'INNER 为本地 @Tool 方法名；MCP 为 mcp_tool.name；TOOL 为自定义工具名',
    `mcp_tool_id`  bigint unsigned null comment 'MCP 工具 mcp_tool.id；INNER / TOOL 类型为空',
    `tool_id`      bigint unsigned null comment '自定义工具 tool.id；INNER / MCP 类型为空',
    `priority`     int          not null default 0 comment '优先级，越小越优先',
    `status`       varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`    bigint not null default 0 comment '租户',

    `feature`      bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`          json null comment '额外信息, 使用json便于查询',
    `creator_id`   bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`      varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`  datetime(3)         not null default current_timestamp(3),
    `modifier_id`  bigint null comment '更新账号ID（iam_account.id）',
    `modifier`     varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`  datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `skill_tool_unique` (`skill_id`, `type`, `tool_name`, `tenant_id`),
    KEY `idx_skill_tool_mcp_tool_id` (`mcp_tool_id`),
    KEY `idx_skill_tool_tool_id` (`tool_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '技能-工具关联';
