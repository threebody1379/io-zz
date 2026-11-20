CREATE TABLE `job_log`
(
    `id`          bigint unsigned primary key auto_increment,
    `server_name` varchar(64)  not null default '' comment '来源服务名（如 iam / infra）',
    `trace_id`    varchar(64)  not null default '' comment '链路traceId',
    `name`        varchar(128) not null default '' comment '任务名称',
    `handler`     varchar(255) not null default '' comment '处理类/handler标识',
    `status`      varchar(32)  not null default '' comment '任务状态：SUCCESS成功/FAIL失败',
    `context`     json null comment '任务上下文(JSON)',
    `result`      json null comment '任务结果(JSON)',
    `start_time`  datetime(3)   null comment '任务开始时间',
    `end_time`    datetime(3)   null comment '任务结束时间',
    `error_msg`   varchar(2048) null comment '失败原因',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null default 0 comment '创建者id',
    `creator`     varchar(64)  not null default '' comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),

    KEY           `idx_job_log_handler` (`handler`, `server_name`),
    KEY           `idx_job_log_create_time` (`create_time`),
    KEY           `idx_job_log_start_time` (`start_time`),
    KEY           `idx_job_log_server_name` (`server_name`)
) COMMENT ='任务日志';
