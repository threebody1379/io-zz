-- ============================================================================
-- 工单（ticket）域建表脚本（项目未上线，只维护这一份全量建表脚本，不出迁移 DDL）
-- 表名与 @TableName 一致；必须含基类字段 tenant_id / feature / ext / creator_id / creator / create_time / modifier_id / modifier / modify_time
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. 工单主档
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`         VARCHAR(64)  NOT NULL COMMENT '工单编号（按租户唯一，创建后不可修改）',
    `title`        VARCHAR(255) NOT NULL COMMENT '标题',
    `content`      VARCHAR(2000) DEFAULT NULL COMMENT '内容/描述',
    `category`     VARCHAR(64)  DEFAULT NULL COMMENT '分类代码（Ticket.Category：CONSULT/FAULT/DEMAND/COMPLAINT）',
    `priority`     VARCHAR(32)  NOT NULL DEFAULT 'NORMAL' COMMENT '优先级代码（Ticket.Priority：LOW/NORMAL/HIGH/URGENT）',
    `status`       VARCHAR(32)  NOT NULL DEFAULT 'PENDING' COMMENT '状态代码（Ticket.Status：PENDING/PROCESSING/RESOLVED/CLOSED）',
    `assignee_id`  BIGINT       DEFAULT NULL COMMENT '处理人ID',
    `assignee_name` VARCHAR(128) DEFAULT NULL COMMENT '处理人姓名',
    `contact`      VARCHAR(128) DEFAULT NULL COMMENT '联系人',
    `phone`        VARCHAR(128) DEFAULT NULL COMMENT '联系电话（加密存储，预留密文长度）',
    `flow_instance_id` BIGINT   DEFAULT NULL COMMENT '关联流程实例ID（flow_instance.id），空表示未挂接审批流',
    `flow_status`  VARCHAR(32)  DEFAULT NULL COMMENT '流程实例状态快照：RUNNING/APPROVED/REJECTED/CANCELLED',
    `handle_group_id`  BIGINT   DEFAULT NULL COMMENT '处理班组ID（ticket_group.id），空表示未分派到班组',
    `handle_group_name` VARCHAR(128) DEFAULT NULL COMMENT '处理班组名称快照',
    `feature`      BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask，如 PINNED=置顶）',
    `ext`          JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `tenant_id`    BIGINT       NOT NULL DEFAULT '0' COMMENT '租户ID（多租户隔离，门店=租户）',
    `creator_id`   BIGINT       DEFAULT NULL COMMENT '创建人ID',
    `creator`      VARCHAR(128) DEFAULT NULL COMMENT '创建人',
    `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `modifier_id`  BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`     VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_code` (`tenant_id`, `code`),
    KEY `idx_tenant_status` (`tenant_id`, `status`),
    KEY `idx_tenant_category` (`tenant_id`, `category`),
    KEY `idx_tenant_assignee` (`tenant_id`, `assignee_id`),
    KEY `idx_tenant_flow` (`tenant_id`, `flow_instance_id`),
    KEY `idx_tenant_group` (`tenant_id`, `handle_group_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工单';

-- ----------------------------------------------------------------------------
-- 2. 班组主档（需租户隔离）
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket_group` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`         VARCHAR(64)  NOT NULL COMMENT '班组编码（按租户唯一，创建后不可修改）',
    `name`         VARCHAR(128) NOT NULL COMMENT '班组名称',
    `org_id`       BIGINT       DEFAULT NULL COMMENT '归属部门（uc_org.id，可选；为空表示纯自建班组）',
    `org_name`     VARCHAR(128) DEFAULT NULL COMMENT '归属部门名称快照',
    `status`       VARCHAR(32)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE 启用 / DISABLE 禁用',
    `feature`      BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask）',
    `ext`          JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `tenant_id`    BIGINT       NOT NULL DEFAULT '0' COMMENT '租户ID（多租户隔离，门店=租户）',
    `creator_id`   BIGINT       DEFAULT NULL COMMENT '创建人ID',
    `creator`      VARCHAR(128) DEFAULT NULL COMMENT '创建人',
    `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `modifier_id`  BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`     VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_code` (`tenant_id`, `code`),
    KEY `idx_tenant_status` (`tenant_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '班组';

-- ----------------------------------------------------------------------------
-- 3. 班组成员（关联表，用户与班组多对多；不建 tenant_id，由父表隔离）
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket_group_item` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `group_id`     BIGINT       NOT NULL COMMENT '班组ID（ticket_group.id）',
    `user_id`      BIGINT       NOT NULL COMMENT '成员用户ID（uc_user.id）',
    `user_name`    VARCHAR(128) DEFAULT NULL COMMENT '成员姓名快照',
    `feature`      BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask）',
    `ext`          JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `creator_id`   BIGINT       DEFAULT NULL COMMENT '创建人ID',
    `creator`      VARCHAR(128) DEFAULT NULL COMMENT '创建人',
    `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `modifier_id`  BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`     VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_group_user` (`group_id`, `user_id`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '班组成员';
