-- 智能体：智能体配置 / 技能关联 / 工具关联 建表脚本
-- 导入前先声明连接字符集，否则客户端默认 latin1 会把中文注释写成乱码
SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;

-- 智能体配置
create table `agent`
(
    `id`               bigint unsigned primary key auto_increment,
    `code`             varchar(64)   not null default '' comment '智能体编码，租户内唯一，运行时按它加载',
    `name`             varchar(128)  not null default '' comment '智能体名称',
    `type`             varchar(32)   not null default 'REACT' comment '类型：REACT / FLOW / SEQUENTIAL / PARALLEL / LLM_ROUTING / SUPERVISOR / LOOP / A2A',
    `description`      varchar(512)  not null default '' comment '简介，列表页展示',
    `avatar`           varchar(2048) not null default '' comment '头像/图标地址',
    `config`           json null comment '扩展配置，随 type 而异；需要本地大模型的形态（ReAct / LLM 路由 / Supervisor）在此存放 systemPrompt / credentialCode / modelCode / temperature / topP，A2A 存放 systemPrompt',
    `saver_type`       varchar(16)   not null default 'MYSQL' comment '会话记忆存储：MYSQL / REDIS',
    `status`           varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `context`          json null comment '技能上下文：对象数组，含 key/description/required/value，被 agent 绑定可由 agent_skill 覆盖',

    `tenant_id`        bigint not null default 0 comment '租户',

    `feature`          bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`              json null comment '额外信息, 使用json便于查询',
    `creator_id`       bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`          varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`      datetime(3)         not null default current_timestamp(3),
    `modifier_id`      bigint null comment '更新账号ID（iam_account.id）',
    `modifier`         varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`      datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `agent_code` (`code`, `tenant_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '智能体配置';

-- 智能体-技能关联（子表，主表为 skill）
create table `agent_skill`
(
    `id`            bigint unsigned primary key auto_increment,
    `agent_id`      bigint unsigned not null comment '所属智能体 agent.id',
    `skill_id`      bigint unsigned not null comment '技能 skill.id',
    `priority`      int          not null default 0 comment '优先级，越小越优先',
    `context`       json null comment '技能上下文：覆盖 skill 中定义的上下文（对象数组）',

    `tenant_id`     bigint not null default 0 comment '租户',

    `feature`       bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`           json null comment '额外信息, 使用json便于查询',
    `creator_id`    bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`       varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`   datetime(3)         not null default current_timestamp(3),
    `modifier_id`   bigint null comment '更新账号ID（iam_account.id）',
    `modifier`      varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`   datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `agent_skill_unique` (`agent_id`, `skill_id`, `tenant_id`),
    KEY `idx_agent_skill_skill_id` (`skill_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '智能体-技能关联';

-- 智能体-工具关联（子表，主表为 mcp_tool / 本地内置工具）
create table `agent_tool`
(
    `id`         bigint unsigned primary key auto_increment,
    `agent_id`   bigint unsigned not null comment '所属智能体 agent.id',
    `type`       varchar(16)  not null default 'INNER' comment '工具来源：INNER=本地工具 / MCP=MCP工具 / TOOL=自定义工具',
    `tool_name`  varchar(256) not null default '' comment 'INNER 为本地 @Tool 方法名；MCP 为 mcp_tool.name；TOOL 为自定义工具名',
    `mcp_tool_id` bigint unsigned null comment 'MCP 工具 mcp_tool.id；INNER / TOOL 类型为空',
    `tool_id`     bigint unsigned null comment '自定义工具 tool.id；INNER / MCP 类型为空',
    `priority`    int          not null default 0 comment '优先级，越小越优先',
    `status`     varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`  bigint not null default 0 comment '租户',

    `feature`    bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`        json null comment '额外信息, 使用json便于查询',
    `creator_id` bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`    varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time` datetime(3)  not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新账号ID（iam_account.id）',
    `modifier`   varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time` datetime(3)  not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `agent_tool_unique` (`agent_id`, `type`, `tool_name`, `tenant_id`),
    KEY `idx_agent_tool_mcp_tool_id` (`mcp_tool_id`),
    KEY `idx_agent_tool_tool_id` (`tool_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '智能体-工具关联';

-- 智能体-知识库关联（子表，主表为 rag 模块的 knowledge）
create table `agent_knowledge`
(
    `id`             bigint unsigned primary key auto_increment,
    `agent_id`       bigint unsigned not null comment '所属智能体 agent.id',
    `knowledge_id`   bigint unsigned not null comment '知识库 knowledge.id（主表为 rag 模块的 knowledge）',
    `knowledge_code` varchar(64)     not null default '' comment '知识库编码，冗余自 knowledge.code，便于按 code 检索，不用回表',
    `top_k`          int             not null default 5 comment '召回条数上限（绑定时设置），该知识库下所有 Collection 共用',
    `similarity_threshold` decimal(10, 4) null comment '相似度阈值（绑定时设置），低于该值的结果丢弃',

    `tenant_id`      bigint not null default 0 comment '租户',

    `feature`        bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`            json null comment '额外信息, 使用json便于查询',
    `creator_id`     bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`        varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`    datetime(3)         not null default current_timestamp(3),
    `modifier_id`    bigint null comment '更新账号ID（iam_account.id）',
    `modifier`       varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`    datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `agent_knowledge_unique` (`agent_id`, `knowledge_id`, `tenant_id`),
    KEY `idx_agent_knowledge_knowledge_id` (`knowledge_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '智能体-知识库关联';

-- 账号-智能体会话关联（子表，主表为 agent；只关联 iam_account，不关联 md_person）
create table `agent_user_session`
(
    `id`          bigint unsigned primary key auto_increment,
    `agent_id`    bigint unsigned not null comment '所属智能体 agent.id',
    `account_id`  bigint unsigned not null comment '所属账号 ID（iam_account.id，ZzAccount.accountId / WebOperator.operatorId）',
    `thread_id`   varchar(64)     not null default '' comment '会话 id（对话框架 threadId，通常为 UUID）',
    `title`       varchar(255)    not null default '' comment '会话名称（对话标题）',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`     varchar(64)  not null comment '创建账号名（ZzAccount.nickName / accountName）',
    `create_time` datetime(3)          not null default current_timestamp(3),
    UNIQUE KEY `agent_user_session_unique` (`agent_id`, `account_id`, `thread_id`, `tenant_id`),
    KEY `idx_agent_user_session_account_id` (`account_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '账号-智能体会话关联';

-- 用户会话消息（子表，主表为 agent_user_session）：对话过程旁路落库的消息流水，
-- 存储结构与 AgentMessage 一一对齐（role / threadId / agent 元信息 / msgs），历史记录可直接按 AgentMessage 渲染
create table `agent_user_msg`
(
    `id`               bigint unsigned primary key auto_increment,
    `session_id`       bigint unsigned not null comment '所属会话 agent_user_session.id（消息归属 agentId/accountId/threadId 全部由会话承载）',
    `role`             varchar(16)     not null default 'user' comment '消息角色（= AgentMessage.role）：user / assistant / tool / system',
    `thread_id`        varchar(64) null comment '对话线程 id（= AgentMessage.threadId）',
    `agent_code`       varchar(64) null comment '归属智能体编码（= AgentMessage.agent.agentCode）',
    `agent_type`       varchar(32) null comment '归属智能体形态（= AgentMessage.agent.type），如 REACT / SEQUENTIAL',
    `output_key`       varchar(64) null comment '产出该消息的节点输出键（= AgentMessage.agent.outputKey），用于按 agent 隔离/折叠',
    `final_output_key` varchar(64) null comment '最终输出键（= AgentMessage.agent.finalOutputKey），前端据此决定展示哪个 agent 的输出',
    `msgs`             json null comment '消息体（= AgentMessage.msgs）：[{type,mimeType,content}]，content 为 text/tool/media；多模态只存对象存储引用，二进制不入库',
    `rag_references`   json null comment '本轮回答命中的知识库引用（= AgentMessage.Type#rag_reference，见 RagReference）：[{knowledgeId,knowledgeName,documents:[{documentId,title,collectionId,collectionName,score,hitCount}]}]，由 RAGAgentHook 召回成功后挂在最终答案那一行',

    `tenant_id`        bigint not null default 0 comment '租户',

    `feature`          bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（HAS_MEDIA=含多模态）',
    `ext`              json null comment '额外信息, 使用json便于查询',
    `creator_id`       bigint       not null comment '创建账号ID（iam_account.id）',
    `creator`          varchar(64)  not null comment '创建账号名（登录昵称/账号名）',
    `create_time`      datetime(3)          not null default current_timestamp(3),
    `modifier_id`      bigint null comment '更新账号ID（iam_account.id）',
    `modifier`         varchar(64) null comment '更新账号名（登录昵称/账号名）',
    `modify_time`      datetime(3)          not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_agent_user_msg_session` (`session_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = '用户会话消息';

-- 存量库升级（建表脚本已含该列时无需重复执行）：会话归属由用户 ID 改为 IAM 账号 ID，数据不变，仅改列名/注释
-- alter table `agent_user_session`
--     change column `user_id` `account_id` bigint unsigned not null comment '所属账号 ID（iam_account.id，ZzAccount.accountId / WebOperator.operatorId）';
-- alter table `agent_user_session`
--     rename index `idx_agent_user_session_user_id` to `idx_agent_user_session_account_id`;

-- 存量库升级（建表脚本已含该列时无需重复执行）：补充知识库引用列
-- alter table `agent_user_msg`
--     add column `rag_references` json null comment '本轮回答命中的知识库引用（= AgentMessage.Type#rag_reference，见 RagReference）' after `msgs`;

-- AgentScope Harness 智能体状态存储（替代默认 JsonFileAgentStateStore）
create table `harness_agent_state`
(
    `id`          bigint unsigned primary key auto_increment,
    `agent_id`    varchar(128)  not null comment 'AgentScope agentId',
    `session_id`  varchar(128)  not null comment '会话 id',
    `state_key`   varchar(128)  not null comment '状态键',
    `state_data`  json          not null comment '状态 JSON 数据',
    `is_list`     tinyint(1)    not null default 0 comment '是否列表状态',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_agent_session_key` (`agent_id`, `session_id`, `state_key`),
    KEY `idx_agent_session` (`agent_id`, `session_id`)
) default charset = utf8mb4 collate = utf8mb4_general_ci comment = 'AgentScope 智能体状态存储';
