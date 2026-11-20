CREATE TABLE `oplog`
(
    `id`          bigint unsigned primary key auto_increment,
    `server_name` varchar(64)   not null default '' comment '来源服务名（如 iam / infra）',
    `trace_id`    varchar(64)   not null default '' comment '链路traceId',
    `name`        varchar(128)  not null default '' comment '操作名称（接口名/业务动作）',
    `handler`     varchar(255)  not null default '' comment '处理类/handler标识',
    `url`         varchar(255)  not null default '' comment '请求路径',
    `ip`          varchar(64)   not null default '' comment '客户端IP',
    `req`         mediumtext    null comment '请求内容(JSON)',
    `resp`        mediumtext    null comment '响应内容(JSON)',
    `op_time`     datetime(3)   null comment '操作发生时间',
    `time_cost`   bigint        not null default 0 comment '耗时(毫秒)',

    `tenant_id`   bigint not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null default 0 comment '创建者id',
    `creator`     varchar(64)   not null default '' comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),

    KEY `idx_oplog_create_time` (`create_time`),
    KEY `idx_oplog_op_time` (`op_time`),
    KEY `idx_oplog_name` (`name`)
) COMMENT ='操作日志';
