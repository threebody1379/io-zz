-- ============================================================================
-- 工单（ticket）域建表脚本（项目未上线，只维护这一份全量建表脚本，不出迁移 DDL）
-- 表名与 @TableName 一致；必须含基类字段 tenant_id / feature / ext / creator_id / creator / create_time / modifier_id / modifier / modify_time
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 0. 工单分类（树形，运行时动态维护；结构参考 report_category）
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket_category` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`         VARCHAR(64)  NOT NULL COMMENT '分类编码（租户内唯一，创建后不可修改）',
    `name`         VARCHAR(128) NOT NULL COMMENT '分类名称',
    `parent_id`    BIGINT       DEFAULT NULL COMMENT '上级分类ID，根节点为空',
    `id_path`      VARCHAR(512) DEFAULT NULL COMMENT 'id路径，分号包裹且含自身的祖先链，如 ;1;2;',
    `priority`     INT          NOT NULL DEFAULT 0 COMMENT '显示顺序（升序）',
    `status`       VARCHAR(32)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE/DISABLE',
    `feature`      BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask）',
    `ext`          JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `tenant_id`    BIGINT       NOT NULL DEFAULT '0' COMMENT '租户ID（多租户隔离）',
    `creator_id`   BIGINT       DEFAULT NULL COMMENT '创建人ID',
    `creator`      VARCHAR(128) DEFAULT NULL COMMENT '创建人',
    `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `modifier_id`  BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`     VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_category_code` (`tenant_id`, `code`),
    KEY `idx_tenant_category_parent` (`tenant_id`, `parent_id`),
    KEY `idx_tenant_category_status` (`tenant_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工单分类';

-- 默认分类（tenant_id=0，ID 与下方默认工单类型的 category_id 对应）
INSERT INTO `ticket_category` (`code`, `name`, `parent_id`, `id_path`, `priority`, `status`, `tenant_id`) VALUES
    ('CONSULT', '咨询', NULL, ';1;', 1, 'ENABLE', 0),
    ('FAULT', '报障', NULL, ';2;', 2, 'ENABLE', 0),
    ('DEMAND', '需求', NULL, ';3;', 3, 'ENABLE', 0),
    ('COMPLAINT', '投诉', NULL, ';4;', 4, 'ENABLE', 0);

-- ----------------------------------------------------------------------------
-- 1. 工单主档
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`         VARCHAR(64)  NOT NULL COMMENT '工单编号（按租户唯一，创建后不可修改）',
    `title`        VARCHAR(255) NOT NULL COMMENT '标题',
    `content`      VARCHAR(2000) DEFAULT NULL COMMENT '内容/描述',
    `biz_type`     VARCHAR(64)  DEFAULT NULL COMMENT '发起工单的业务类型（业务侧大写代码，如 ORDER 订单）',
    `biz_no`       VARCHAR(128) DEFAULT NULL COMMENT '发起工单的业务单号（如订单号），空表示非业务单据发起',
    `type_id`      BIGINT       DEFAULT NULL COMMENT '工单类型ID（ticket_type.id）',
    `type_name`    VARCHAR(128) DEFAULT NULL COMMENT '工单类型名称快照',
    `category_id`  BIGINT       DEFAULT NULL COMMENT '分类ID（ticket_category.id）',
    `priority`     VARCHAR(32)  NOT NULL DEFAULT 'NORMAL' COMMENT '优先级代码（Ticket.Priority：LOW/NORMAL/HIGH/URGENT）',
    `status`       VARCHAR(32)  NOT NULL DEFAULT 'PENDING' COMMENT '状态代码（Ticket.Status：PENDING/PROCESSING/APPROVING/RESOLVED/CLOSED）',
    `assignee_person_id`  BIGINT       DEFAULT NULL COMMENT '处理人人员ID（md_person.id）',
    `assignee_person_name` VARCHAR(128) DEFAULT NULL COMMENT '处理人姓名快照（MDM 人员）',
    `contact`      VARCHAR(128) DEFAULT NULL COMMENT '联系人',
    `phone`        VARCHAR(128) DEFAULT NULL COMMENT '联系电话（加密存储，预留密文长度）',
    `flow_instance_id` BIGINT   DEFAULT NULL COMMENT '关联流程实例ID（flow_instance.id），空表示未挂接审批流',
    `flow_status`  VARCHAR(32)  DEFAULT NULL COMMENT '流程实例状态快照：RUNNING/APPROVED/REJECTED/CANCELLED',
    `handle_work_group_id`   BIGINT       DEFAULT NULL COMMENT '处理工作组ID（flow_work_group.id），空表示未分派到工作组',
    `handle_work_group_name` VARCHAR(128) DEFAULT NULL COMMENT '处理工作组名称快照',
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
    KEY `idx_tenant_category` (`tenant_id`, `category_id`),
    KEY `idx_tenant_type` (`tenant_id`, `type_id`),
    KEY `idx_tenant_assignee_person` (`tenant_id`, `assignee_person_id`),
    KEY `idx_tenant_flow` (`tenant_id`, `flow_instance_id`),
    KEY `idx_tenant_work_group` (`tenant_id`, `handle_work_group_id`),
    KEY `idx_tenant_biz` (`tenant_id`, `biz_type`, `biz_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工单';

-- ----------------------------------------------------------------------------
-- 1.1 工单 SLA 档案（与 ticket 一对一；配置快照 + 计时时钟 + 结果留痕）
--     无档案即表示该工单未匹配到 SLA 配置，SLA 不启用
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket_sla` (
    `id`                   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `ticket_id`            BIGINT       NOT NULL COMMENT '工单ID（ticket.id），一单一档',
    `config_id`            BIGINT       DEFAULT NULL COMMENT '命中并快照的SLA配置ID（ticket_sla_config.id）',
    `level`                VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'SLA等级：NORMAL/WARN/URGENT/BREACH/MET/MISSED',
    `response_minutes`     INT          DEFAULT NULL COMMENT '创建时快照的响应时限（分钟）',
    `resolve_minutes`      INT          DEFAULT NULL COMMENT '创建时快照的解决时限（分钟）',
    `warn_percent`         INT          DEFAULT NULL COMMENT '创建时快照的预警阈值（百分比）',
    `escalate_percent`     INT          DEFAULT NULL COMMENT '创建时快照的升级阈值（百分比）',
    `start_time`           DATETIME     NOT NULL COMMENT '计时起点（工单创建时刻）',
    `respond_deadline`     DATETIME     DEFAULT NULL COMMENT '首次响应截止时间（响应后保留用于统计）',
    `resolve_deadline`     DATETIME     DEFAULT NULL COMMENT '解决截止时间',
    `respond_time`         DATETIME     DEFAULT NULL COMMENT '首次响应时间（claim 或指派到人）',
    `resolve_time`         DATETIME     DEFAULT NULL COMMENT '解决时间（状态进入 RESOLVED/CLOSED）',
    `paused_at`            DATETIME     DEFAULT NULL COMMENT '暂停开始时间；非空表示暂停中（审批中/人工挂起）',
    `paused_millis`        BIGINT       NOT NULL DEFAULT 0 COMMENT '累计暂停毫秒数',
    `feature`              BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask）',
    `ext`                  JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `tenant_id`            BIGINT       NOT NULL DEFAULT '0' COMMENT '租户ID（多租户隔离）',
    `creator_id`           BIGINT       DEFAULT NULL COMMENT '创建人ID',
    `creator`              VARCHAR(128) DEFAULT NULL COMMENT '创建人',
    `create_time`          DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `modifier_id`          BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`             VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`          DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_ticket` (`tenant_id`, `ticket_id`),
    KEY `idx_tenant_level_deadline` (`tenant_id`, `level`, `resolve_deadline`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工单SLA档案';

-- ----------------------------------------------------------------------------
-- 2. 工单类型配置（分类细化的业务类型，绑定默认处理组/分配策略/审批流程）
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket_type` (
    `id`                       BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`                     VARCHAR(64)  NOT NULL COMMENT '类型编码（租户内唯一）',
    `name`                     VARCHAR(128) NOT NULL COMMENT '类型名称',
    `description`              VARCHAR(500) DEFAULT NULL COMMENT '类型说明',
    `category_id`               BIGINT       NOT NULL COMMENT '归属分类ID（ticket_category.id）',
    `flow_template_code`       VARCHAR(128) DEFAULT NULL COMMENT '绑定的 flow 流程模板编码（租户内唯一）',
    `default_priority`         VARCHAR(32)  NOT NULL DEFAULT 'NORMAL' COMMENT '默认优先级（Ticket.Priority）',
    `default_work_group_id`    BIGINT       DEFAULT NULL COMMENT '默认处理工作组ID',
    `default_work_group_name`  VARCHAR(128) DEFAULT NULL COMMENT '默认处理工作组名称快照',
    `default_dispatch_strategy` VARCHAR(32) NOT NULL DEFAULT 'MANUAL' COMMENT '默认分配策略：MANUAL/LEAST_LOAD',
    `sort`                     INT          NOT NULL DEFAULT 0 COMMENT '展示顺序（升序）',
    `status`                   VARCHAR(32)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE/DISABLE',
    `feature`                  BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask）',
    `ext`                      JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `tenant_id`                BIGINT       NOT NULL DEFAULT '0' COMMENT '租户ID（多租户隔离）',
    `creator_id`               BIGINT       DEFAULT NULL COMMENT '创建人ID',
    `creator`                  VARCHAR(128) DEFAULT NULL COMMENT '创建人',
    `create_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `modifier_id`              BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`                 VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`              DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_type_code` (`tenant_id`, `code`),
    KEY `idx_tenant_type_category` (`tenant_id`, `category_id`, `status`),
    KEY `idx_tenant_type_flow` (`tenant_id`, `flow_template_code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工单类型配置';

-- 默认类型（tenant_id=0；流程编码需由各租户在管理端补充）
INSERT INTO `ticket_type`
    (`code`, `name`, `description`, `category_id`, `default_priority`, `default_dispatch_strategy`, `sort`, `status`, `tenant_id`)
VALUES
    ('CONSULT', '咨询', '咨询类工单', 1, 'NORMAL', 'MANUAL', 1, 'ENABLE', 0),
    ('FAULT', '报障', '故障报修类工单', 2, 'HIGH', 'LEAST_LOAD', 2, 'ENABLE', 0),
    ('DEMAND', '需求', '需求类工单', 3, 'NORMAL', 'MANUAL', 3, 'ENABLE', 0),
    ('COMPLAINT', '投诉', '投诉类工单', 4, 'URGENT', 'LEAST_LOAD', 4, 'ENABLE', 0);

-- ----------------------------------------------------------------------------
-- 3. SLA 时限配置（按分类 + 优先级匹配；category_id/priority 为空表示兜底）
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket_sla_config` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `category_id`  BIGINT       DEFAULT NULL COMMENT '工单分类ID（ticket_category.id）；为空匹配所有分类',
    `priority`     VARCHAR(32)  DEFAULT NULL COMMENT '工单优先级；为空匹配所有优先级',
    `response_minutes` INT      NOT NULL COMMENT '首次响应时限（分钟）',
    `resolve_minutes`  INT      NOT NULL COMMENT '解决时限（分钟）',
    `warn_percent`     INT      NOT NULL DEFAULT 70 COMMENT '预警阈值（百分比）',
    `escalate_percent` INT      NOT NULL DEFAULT 90 COMMENT '升级阈值（百分比）',
    `status`       VARCHAR(32)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE/DISABLE',
    `feature`      BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask）',
    `ext`          JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `tenant_id`    BIGINT       NOT NULL DEFAULT '0' COMMENT '租户ID（多租户隔离）',
    `creator_id`   BIGINT       DEFAULT NULL COMMENT '创建人ID',
    `creator`      VARCHAR(128) DEFAULT NULL COMMENT '创建人',
    `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `modifier_id`  BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`     VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_cat_priority` (`tenant_id`, `category_id`, `priority`),
    KEY `idx_tenant_status` (`tenant_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'SLA时限配置';

-- 默认时限（tenant_id=0；新租户复制后可按分类/优先级覆盖）
INSERT INTO `ticket_sla_config` (`category_id`, `priority`, `response_minutes`, `resolve_minutes`, `warn_percent`, `escalate_percent`, `status`, `tenant_id`) VALUES
(NULL, NULL, 240, 1440, 70, 90, 'ENABLE', 0),
(NULL, 'URGENT', 30, 240, 70, 90, 'ENABLE', 0),
(NULL, 'HIGH', 60, 480, 70, 90, 'ENABLE', 0),
(NULL, 'NORMAL', 240, 1440, 70, 90, 'ENABLE', 0),
(NULL, 'LOW', 480, 4320, 70, 90, 'ENABLE', 0);

-- ----------------------------------------------------------------------------
-- 4. 工单沟通记录（与 ticket 一对多；记录处理过程中客服与客户的沟通往来）
--    type: PHONE/WECHAT/EMAIL/SMS/IN_PERSON/OTHER；direction: IN 客户发起 / OUT 客服发起
--    communicate_time 为沟通发生时间；空表示录入即沟通，查询时可按工单倒序展示
-- ----------------------------------------------------------------------------
CREATE TABLE `ticket_communication` (
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `ticket_id`         BIGINT       NOT NULL COMMENT '工单ID（ticket.id）',
    `type`              VARCHAR(32)  NOT NULL DEFAULT 'OTHER' COMMENT '沟通方式：PHONE/WECHAT/EMAIL/SMS/IN_PERSON/OTHER',
    `direction`         VARCHAR(16)  NOT NULL DEFAULT 'OUT' COMMENT '沟通方向：IN 客户发起 / OUT 客服发起',
    `content`           VARCHAR(2000) NOT NULL COMMENT '沟通内容',
    `contact`           VARCHAR(128) DEFAULT NULL COMMENT '沟通对象（对方联系人）',
    `communicate_time`  DATETIME     DEFAULT NULL COMMENT '沟通发生时间；空表示取创建时间',
    `feature`           BIGINT       NOT NULL DEFAULT '0' COMMENT '特性位（BitMask）',
    `ext`               JSON         DEFAULT NULL COMMENT '扩展字段（JSON）',
    `tenant_id`         BIGINT       NOT NULL DEFAULT '0' COMMENT '租户ID（多租户隔离）',
    `creator_id`        BIGINT       DEFAULT NULL COMMENT '创建人ID（录入人）',
    `creator`           VARCHAR(128) DEFAULT NULL COMMENT '创建人（录入人）',
    `create_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（录入时间）',
    `modifier_id`       BIGINT       DEFAULT NULL COMMENT '修改人ID',
    `modifier`          VARCHAR(128) DEFAULT NULL COMMENT '修改人',
    `modify_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '修改时间',
    PRIMARY KEY (`id`),
    KEY `idx_tenant_ticket` (`tenant_id`, `ticket_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工单沟通记录';

