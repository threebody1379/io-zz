CREATE TABLE `dts_task`
(
    `id`          bigint unsigned primary key auto_increment,
    `servername`  varchar(64)    not null default '' comment '来源服务名（如 iam / infra）',
    `scene`       varchar(128)   not null default '' comment '业务场景（如 account_import）',
    `type`        varchar(32)    not null default '' comment '任务类型：IMPORT导入/EXPORT导出',
    `status`      varchar(32)    not null default '' comment '任务状态：PENDING/PROCESSING/SUCCESS/FAIL',
    `filename`    varchar(255)   not null default '' comment '文件名',
    `url`         varchar(1024)  not null default '' comment '文件下载地址',
    `fail_msg`    varchar(2048)  null     comment '失败原因',
    `row_count`   int            null     comment '数据行数',
    `end_time`    datetime(3)    null     comment '结束时间',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `tenant_id`   bigint not null default 0 comment '租户',
    `creator_id`  bigint not null default 0 comment '创建者id',
    `creator`     varchar(64) not null default '' comment '创建者',
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint not null default 0 comment '更新者id',
    `modifier`    varchar(64) not null default '' comment '更新者',
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),

    KEY `idx_dts_task_servername` (`servername`),
    KEY `idx_dts_task_scene` (`scene`),
    KEY `idx_dts_task_type` (`type`),
    KEY `idx_dts_task_status` (`status`),
    KEY `idx_dts_task_create_time` (`create_time`)
) COMMENT ='上传下载中心任务';
