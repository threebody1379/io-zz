-- 短信模块建表脚本

CREATE TABLE `sms_provider`
(
    `id`          bigint unsigned primary key auto_increment,
    `name`        varchar(128) not null default '' comment '配置名称（展示用）',
    `code`        varchar(64)  not null default '' comment '供应商编码（唯一键，sms_template.providers[].code 引用它）',
    `type`        varchar(32)  not null default '' comment '供应商类型（MOCK / ALIYUN），决定 Provider 实现类与 config 结构',
    `config`      json         null comment '供应商配置（JSON；按 type 对应的结构存放，如 MOCK 走 failRate）',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建者id',
    `creator`     varchar(64)  not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `sms_provider_code` (`code`)
) comment = '短信供应商配置';

CREATE TABLE `sms_template`
(
    `id`              bigint unsigned primary key auto_increment,
    `name`            varchar(128) not null default '' comment '模板名称（展示用）',
    `code`            varchar(128) not null default '' comment '模板编码（唯一键；调用方入参 code 对应此字段）',
    `type`            varchar(32)  not null default 'NOTIFY' comment '模板类型：NOTIFY / MARKETING / VERIFY_CODE',
    `content`         text         null comment '短信内容模板（支持占位符，如 ${code}）',
    `status`          varchar(32)  not null default 'ENABLED' comment '模板状态：PENDING / ENABLED / DISABLED',
    `providers`       json         null comment '供应商路由列表（元素 {code, name, msgCode, signName, priority}）',
    `max_retry_count` int          not null default 3 comment '最大重试次数',
    `limit_rule`      json         null comment '发送限制规则（JSON；如发送窗口期/同一接收方次数上限），为空表示不限流',

    `tenant_id`       bigint not null default 0 comment '租户',

    `feature`         bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`             json null comment '额外信息, 使用json便于查询',
    `creator_id`      bigint        not null comment '创建者id',
    `creator`         varchar(64)   not null comment '创建者',
    `create_time`     datetime(3)         not null default current_timestamp(3),
    `modifier_id`     bigint null comment '更新者id',
    `modifier`        varchar(64) null comment '更新者',
    `modify_time`     datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `sms_template_code` (`code`)
) comment = '短信模板配置';

CREATE TABLE `sms_msg`
(
    `id`             bigint unsigned primary key auto_increment,
    `template_id`    bigint unsigned not null default 0 comment '关联的模板ID（冗余，便于追溯）',
    `template_code`  varchar(128) not null default '' comment '关联的模板编码（冗余，便于追溯）',
    `mobile`         varchar(32)  not null default '' comment '接收手机号',
    `status`         varchar(16)  not null default 'PROCESSING' comment '发送状态：PROCESSING / DELIVERED / FAILED / RECEIVED / UNRECEIVED',
    `send_time`      datetime(3) null comment '提交到供应商时间',
    `report_time`    datetime(3) null comment '供应商回执时间',
    `content_params` json         null comment '渲染短信内容时的业务参数',
    `content`        varchar(1024) not null default '' comment '最终渲染后的短信内容',
    `biz_type`       varchar(32)  not null default '' comment '业务类型',
    `biz_no`         varchar(64)  not null default '' comment '业务单号',
    `batch_id`       bigint unsigned not null default 0 comment '批量发送批次ID',
    `provider_meta`  json         null comment '当前发送的供应商信息快照（{code, name, msgCode, signName, priority}）',
    `provider_msg_id` varchar(64) not null default '' comment '供应商返回的消息ID（如阿里云流水号，用于查询回执）',
    `fail_count`     int          not null default 0 comment '已失败重试次数',

    `tenant_id`      bigint not null default 0 comment '租户',

    `feature`        bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（SYNC 同步发送 / ASYNC 异步发送）',
    `ext`            json null comment '额外信息, 使用json便于查询',
    `creator_id`     bigint        not null comment '创建者id',
    `creator`        varchar(64)   not null comment '创建者',
    `create_time`    datetime(3)         not null default current_timestamp(3),
    `modifier_id`    bigint null comment '更新者id',
    `modifier`       varchar(64) null comment '更新者',
    `modify_time`    datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_sms_msg_template_id` (`template_id`),
    KEY `idx_sms_msg_mobile` (`mobile`),
    KEY `idx_sms_msg_batch_id` (`batch_id`)
) comment = '短信发送记录';
