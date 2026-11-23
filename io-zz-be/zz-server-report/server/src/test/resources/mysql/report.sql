-- 报表分类（树形，运行时动态维护）：报表分类不是固定枚举，按业务分组自由维护，report_def.category_id 引用本表
CREATE TABLE `report_category`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '分类编码（租户内唯一）',
    `name`        varchar(128)  not null default '' comment '分类名称',
    `parent_id`   bigint unsigned null default null comment '上级分类，根节点为 null',
    `id_path`     varchar(512)  not null default '' comment 'id路径 分号: 分割',
    `priority`    int           not null default 0 comment '显示顺序',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint        not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)   not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64)   null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_report_category_code` (`tenant_id`, `code`),
    KEY           `idx_report_category_parent_id` (`parent_id`)
) COMMENT ='报表分类（树形）';

-- 数据集：一条记录 = 一份可复用查询（统一用 dsl 描述并翻译成 SPL；dsl 为空时用手写 spl）
-- 列表报表是「数据集 + 列表展示配置」，大屏的每个图表按 dataset_id 引用数据集，因此数据集独立成表
-- spl 以 = 开头为 SPL 表达式；call xxx.dfx(?,?) 为脚本调用，脚本目录/数据源见 resources/raqsoftConfig.xml
CREATE TABLE `report_dataset`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null comment '数据集编码（租户内唯一）',
    `name`        varchar(128)  not null comment '数据集名称',
    `category_id` bigint unsigned not null default 0 comment '数据集分类ID（report_category.id）',
    `data_source` varchar(64)   not null default '' comment '数据源编码（report_datasource.code，SPL connect("code")）',
    `dsl`         text          null comment '统一查询 DSL（JSON），非空时翻译成 SPL 执行',
    `spl`         text          null comment '手写 SPL（DSL 为空时使用）',
    `param_def`   text          null comment '查询参数定义（JSON 数组文本），参数按 ? 顺序绑定',
    `description` varchar(512)  not null default '' comment '数据集说明',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `priority`    int           not null default 0 comment '显示顺序（升序）',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)   not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64)   null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_report_dataset_code` (`tenant_id`, `code`),
    KEY           `idx_report_dataset_category_id` (`category_id`),
    KEY           `idx_report_dataset_status` (`status`)
) COMMENT ='报表数据集（SPL 查询定义）';

-- 报表定义：一条记录 = 一个展示配置（列表 / 大屏），查询数据来自 report_dataset，报表本身不存 DSL
-- dataset_id：列表报表的唯一数据集（必填）；大屏报表可为 0（数据由画布组件各自引用，可多个数据集）
-- view_config：展示配置 JSON，列表为列配置，大屏为画布布局（组件按 datasetId 引用数据集）
CREATE TABLE `report_def`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null comment '报表编码（租户内唯一）',
    `name`        varchar(128)  not null comment '报表名称',
    `category_id` bigint unsigned not null default 0 comment '报表分类ID（report_category.id）',
    `mode`        varchar(16)   not null default 'LIST' comment '报表模式：LIST 列表 / SCREEN 大屏',
    `dataset_id`  bigint unsigned not null default 0 comment '主数据集ID（report_dataset.id）',
    `view_config` text          null comment '展示配置（JSON）：列表列配置 / 大屏画布布局',
    `description` varchar(512)  not null default '' comment '报表说明',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `priority`    int           not null default 0 comment '显示顺序（升序）',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)   not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64)   null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_report_def_code` (`tenant_id`, `code`),
    KEY           `idx_report_def_category_id` (`category_id`),
    KEY           `idx_report_def_dataset_id` (`dataset_id`),
    KEY           `idx_report_def_status` (`status`)
) COMMENT ='报表定义（展示配置）';

-- 报表数据源：由表维护的 JDBC 数据源，启用后动态写入 SPL 外部配置，SPL 里 connect("code") 引用
-- password 使用 AES 加密存储（@EncryptField），对外接口不返回密码，留空表示不修改
CREATE TABLE `report_datasource`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null comment '数据源编码（租户内唯一，SPL 中 connect("code")）',
    `name`          varchar(128)  not null comment '数据源名称',
    `type`          varchar(32)   not null comment '类型：MYSQL / POSTGRESQL / MARIADB / ORACLE / SQL_SERVER / CLICKHOUSE / OTHER',
    `host`          varchar(255)  null comment '主机地址',
    `port`          int           null comment '端口，空则用类型默认端口',
    `database_name` varchar(128)  null comment '数据库名（Oracle 为 service name）',
    `schema_name`   varchar(128)  null comment '模式名（PostgreSQL/Oracle 需要时填写）',
    `jdbc_url`      varchar(1024) not null comment '完整 JDBC URL，优先于 host/port/database_name 拼接',
    `driver_class`  varchar(128)  not null comment 'JDBC 驱动类',
    `username`      varchar(128)  null comment '数据库连接用户名（非平台账号）',
    `password`      varchar(512)  null comment '密码（AES 加密存储）',
    `test_query`    varchar(128)  null comment '连接测试语句，空则按类型默认',
    `params`        text          null comment '额外连接属性（JSON 文本，预留）',
    `description`   varchar(512)  not null default '' comment '数据源说明',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `priority`      int           not null default 0 comment '显示顺序（升序）',

    `tenant_id`     bigint        not null default 0 comment '租户',
    `feature`       bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`           json          null comment '额外信息, 使用json便于查询',
    `creator_id`    bigint        not null comment '创建账号ID（iam_account.id）',
    `creator`       varchar(64)   not null comment '创建账号名（登录昵称/账号名）',
    `create_time`   datetime(3)   not null default current_timestamp(3),
    `modifier_id`   bigint        null comment '更新账号ID（iam_account.id）',
    `modifier`      varchar(64)   null comment '更新账号名（登录昵称/账号名）',
    `modify_time`   datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_report_datasource_code` (`tenant_id`, `code`),
    KEY `idx_report_datasource_type` (`type`),
    KEY `idx_report_datasource_status` (`status`)
) COMMENT ='报表数据源（JDBC）';
