CREATE TABLE `oss_provider`
(
    `id`             bigint unsigned primary key auto_increment,
    `type`           VARCHAR(32)   NOT NULL DEFAULT '' COMMENT '服务商类型（唯一键）：FILE / MIN_IO / ALI_OSS',
    `endpoint`       VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '访问端点（endpoint）',
    `config`         JSON NULL COMMENT '服务商配置（按 type 对应的结构存放，如 OssConfig：accessKey / accessSecret / region）',
    `priority`       INT           NOT NULL DEFAULT 100 COMMENT '优先级（数值越小优先级越高）',
    `status`         VARCHAR(16)   NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',

    `tenant_id`      bigint not null default 0 comment '租户',

    `feature`        bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`            json null comment '额外信息, 使用json便于查询',
    `creator_id`     bigint not null comment '创建者id',
    `creator`        varchar(64) not null comment '创建者',
    `create_time`    datetime(3) not null default current_timestamp(3),
    `modifier_id`    bigint null comment '更新者id',
    `modifier`       varchar(64) null comment '更新者',
    `modify_time`    datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_oss_provider_type` (`type`, `tenant_id`)
) COMMENT ='对象存储服务商配置';

CREATE TABLE `oss_provider_bucket`
(
    `id`               bigint unsigned primary key auto_increment,
    `provider_id`      bigint unsigned not null default 0 comment '所属服务商 id（oss_provider.id）',
    `name`             VARCHAR(255) NOT NULL DEFAULT '' COMMENT '桶名称（云厂商实际 bucket 名）',
    `alias`            VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '桶别名（业务侧标识，如 avatar / receipt；上传时按 alias 选桶）',
    `allow_suffix`     JSON NULL COMMENT '允许的文件后缀（小写，不含点），如 ["jpg","png"]；空表示不限制',
    `forbidden_suffix` JSON NULL COMMENT '禁止的文件后缀（小写，不含点），优先于 allow_suffix 判断',
    `limit_file_size`  bigint       NOT NULL DEFAULT 0 COMMENT '单文件大小上限（字节），0 表示不限制',
    `alc_type`         VARCHAR(16)  NOT NULL DEFAULT 'PRIVATE' COMMENT '访问权限：PUBLIC / PRIVATE',
    `status`           VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',
    `priority`         INT           NOT NULL DEFAULT 100 COMMENT '优先级（数值越小优先级越高，多桶时按此排序使用）',

    `tenant_id`        bigint not null default 0 comment '租户',

    `feature`          bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`              json null comment '额外信息, 使用json便于查询',
    `creator_id`       bigint not null comment '创建者id',
    `creator`          varchar(64) not null comment '创建者',
    `create_time`      datetime(3) not null default current_timestamp(3),
    `modifier_id`      bigint null comment '更新者id',
    `modifier`         varchar(64) null comment '更新者',
    `modify_time`      datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_oss_provider_bucket_provider_id` (`provider_id`),
    UNIQUE KEY `uk_oss_provider_bucket_alias` (`alias`, `tenant_id`)
) COMMENT ='对象存储桶配置';

CREATE TABLE `oss_file`
(
    `id`          bigint unsigned primary key auto_increment,
    `file_key`    VARCHAR(512)  NOT NULL DEFAULT '' COMMENT '对象唯一 key（provider + bucket 下的存储路径）',
    `provider_id` bigint unsigned not null default 0 comment '所属服务商 id（oss_provider.id）',
    `bucket_id`   bigint unsigned not null default 0 comment '所属桶 id（oss_provider_bucket.id）',
    `name`        VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '原始文件名',
    `suffix`      VARCHAR(32)   NOT NULL DEFAULT '' COMMENT '文件后缀（小写，不含点）',
    `file_type`   VARCHAR(16)   NOT NULL DEFAULT 'OTHER' COMMENT '文件分类：IMG / VIDEO / DOC / PDF / AUDIO / OTHER',
    `mime`        VARCHAR(128)  NOT NULL DEFAULT '' COMMENT 'MIME 类型',
    `size`        bigint        NOT NULL DEFAULT 0 COMMENT '文件大小（字节）',
    `md5`         VARCHAR(32)   NOT NULL DEFAULT '' COMMENT '文件内容 MD5（32 位十六进制）',
    `url`         VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '访问 URL（私有桶为带签名临时地址或可换取地址）',
    `biz_type`    VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '业务类型（如 avatar / receipt / chat）',
    `biz_no`      VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '业务单号（业务侧标识，便于追溯）',
    `upload_time` datetime(3) NULL COMMENT '上传完成时间',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_oss_file_file_key` (`file_key`, `bucket_id`),
    KEY `idx_oss_file_biz` (`biz_type`, `biz_no`),
    KEY `idx_oss_file_bucket_id` (`bucket_id`),
    -- url 为 varchar(1024)，utf8mb4 下整列索引超过 3072 字节上限，改用前缀索引
    KEY `idx_oss_file_url` (`url`(768))
) COMMENT ='对象存储文件元数据';
