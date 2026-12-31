-- 智能体：知识库 / Collection / 向量数据源 / 文档 建表脚本
-- 导入前先声明连接字符集，否则客户端默认 latin1 会把中文注释写成乱码
SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;

-- 知识库
create table `knowledge`
(
    `id`                       bigint unsigned primary key auto_increment,
    `knowledge_data_source_id` bigint unsigned null comment '所属向量数据源 knowledge_data_source.id，该库下所有 Collection 统一落在这个实例上',
    `credential_code`          varchar(128) not null default '' comment '向量(嵌入)模型凭证编码，关联 credential.code',
    `model_code`               varchar(128) not null default '' comment '向量(嵌入)模型编码，关联 model.code(type=EMBEDDING)，为空取凭证默认模型',
    `code`                     varchar(64)  not null default '' comment '知识库编码，租户内唯一',
    `name`        varchar(128) not null default '' comment '知识库名称',
    `tags`        json null comment '标签（JSON 数组）',
    `description` varchar(512) not null default '' comment '简介，列表页展示',
    `status`      varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `knowledge_code` (`code`, `tenant_id`),
    KEY `idx_knowledge_ds_id` (`knowledge_data_source_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '知识库';

-- 向量数据源（Qdrant 等）
create table `knowledge_data_source`
(
    `id`        bigint unsigned primary key auto_increment,
    `code`      varchar(64)  not null default '' comment '数据源编码，租户内唯一',
    `name`      varchar(128) not null default '' comment '数据源名称',
    `type`      varchar(32)  not null default 'QDRANT' comment '向量库类型：QDRANT',
    `url`       varchar(2048) not null default '' comment '服务地址，如 http://127.0.0.1:6333',
    `username`  varchar(128) not null default '' comment '用户名，可为空',
    `password`  varchar(256) not null default '' comment '访问密码或 apiKey（@EncryptField 加密存储，列长已按密文预留）',
    `status`    varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id` bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `knowledge_data_source_code` (`code`, `tenant_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '向量数据源';

-- 知识库 Collection
create table `knowledge_collection`
(
    `id`           bigint unsigned primary key auto_increment,
    `knowledge_id` bigint unsigned not null comment '所属知识库 knowledge.id，数据源由该知识库统一决定',
    `knowledge_data_source_id` bigint unsigned not null default 0 comment '冗余字段：所属向量数据源 knowledge_data_source.id，由所属 Knowledge 决定；用于同一数据源下 Collection 名称唯一',
    `name`                      varchar(128) not null default '' comment 'Collection 名称',
    `tags`                      json null comment '标签（JSON 数组）',
    `embedding_dim`             int          not null default 1024 comment '向量维度，通常 1024',
    `distance`                  varchar(32)  not null default 'COSINE' comment '向量距离度量方式，如 EUCLID/COSINE/DOT/MANHATTAN',
    `description`               varchar(512) not null default '' comment '简介，列表页展示',
    `status`                    varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`                 bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `knowledge_collection_name` (`name`, `knowledge_data_source_id`),
    KEY `idx_knowledge_collection_knowledge_id` (`knowledge_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '知识库Collection';

-- 知识库文档
create table `knowledge_document`
(
    `id`                      bigint unsigned primary key auto_increment,
    `knowledge_id`            bigint unsigned not null comment '所属知识库 knowledge.id',
    `knowledge_collection_id` bigint unsigned null comment '所属 Collection knowledge_collection.id',
    `title`                   varchar(256) not null default '' comment '文档标题',
    `file_url`                varchar(2048) not null default '' comment '原始文件地址',
    `raw_content`             longtext null comment '解析后的正文，切片前的原始文本',
    `parser_type`             varchar(32) null comment '解析器类型：TIKA / DOCLING',
    `chunk_strategy`          varchar(32) null comment '分片策略',
    `parse_config`            json null comment '解析参数：Docling 远端地址/apiKey/OCR/超时等',
    `chunk_config`            json null comment '分片参数：单片大小/重叠',
    `processing_status`       varchar(16)  not null default 'PENDING' comment '处理状态：PENDING / PROCESSING / PROCESSED / FAILED',
    `status`                  varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`               bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新账号ID（iam_account.id）',
    `modifier`    varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_knowledge_document_knowledge_id` (`knowledge_id`),
    KEY `idx_knowledge_document_collection_id` (`knowledge_collection_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '知识库文档';
