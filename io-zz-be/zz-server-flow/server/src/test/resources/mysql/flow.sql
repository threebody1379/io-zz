-- 流程引擎（flow）建表脚本：表单定义 / 审批流程定义 / 流程实例（申请单）与审批任务

-- 流程表单定义（表单头）
create table `flow_form`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '表单编码（租户内唯一）',
    `name`        varchar(128)  not null default '' comment '表单名称',
    `description` varchar(512)  not null default '' comment '表单说明',
    `version`     int           not null default 1 comment '版本号',
    `status`      varchar(16)   not null default 'DRAFT' comment '状态：DRAFT / ENABLED / DISABLED',
    `props`       json          null comment '额外属性（设计器 option 全局配置等）',

    `tenant_id`   bigint        not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_form_code` (`code`, `tenant_id`)
) comment = '流程表单定义';

-- 流程表单条目（与 flow_form 一对多）
create table `flow_form_item`
(
    `id`           bigint unsigned primary key auto_increment,
    `form_id`      bigint unsigned not null default 0 comment '所属表单ID',
    `code`         varchar(64)   not null default '' comment '字段编码（表单内唯一）',
    `name`         varchar(128)  not null default '' comment '字段名称/标签',
    `type`         varchar(32)   not null default '' comment '条目类型：存储设计器原始类型（如 input/select），白名单见 FormItem.Type',
    `sort`         int           not null default 0 comment '显示排序（升序）',
    `props`        json          null comment '额外属性：组件 props（含 placeholder 等）、默认值 value、校验 validate、选项 options 等',

    `tenant_id`    bigint        not null default 0 comment '租户',

    `feature`      bigint unsigned not null default 0 comment '特性标识。bit 位：REQUIRED(1)/READONLY(2)/HIDDEN(4)',
    `ext`          json          null comment '额外信息, 使用json便于查询',
    `creator_id`   bigint        not null comment '创建者id',
    `creator`      varchar(64)   not null comment '创建者',
    `create_time`  datetime(3)   not null default current_timestamp(3),
    `modifier_id`  bigint        null comment '更新者id',
    `modifier`     varchar(64)   null comment '更新者',
    `modify_time`  datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_form_item_code` (`form_id`, `code`),
    KEY           `idx_flow_form_item_form_id` (`form_id`)
) comment = '流程表单条目';

-- 审批流程定义（模板）
create table `flow_template`
(
    `id`             bigint unsigned primary key auto_increment,
    `category_id`    bigint unsigned not null default 0 comment '流程分类ID',
    `code`           varchar(64)   not null default '' comment '流程编码（租户内唯一）',
    `name`           varchar(128)  not null default '' comment '流程名称',
    `description`    varchar(512)  not null default '' comment '流程说明',
    `icon`           varchar(256)  not null default '' comment '图标',
    `form_id`        bigint unsigned null comment '关联表单ID',
    `flowable_def_id` varchar(128) null comment 'Flowable 流程定义ID（部署后返回）',
    `bpmn_xml`       text         null comment 'BPMN 2.0 流程定义XML（设计器产物，部署时以此为源）',
    `version`        int           not null default 1 comment '版本号',
    `priority`       int           not null default 0 comment '显示顺序（升序）',
    `status`         varchar(16)   not null default 'DRAFT' comment '状态：DRAFT / ENABLED / DISABLED',
    `start_scope`    varchar(32)   null comment '可发起的数据范围：ALL / ORG / ORG_AND_CHILD / CUSTOM_ORG / CUSTOM_USER / SELF',
    `data_scope_ids` json          null comment '自定义范围ID列表（CUSTOM_ORG 时为组织ID，CUSTOM_USER 时为人员ID）',
    `owner_person_id`       bigint        null comment '流程管理员ID',
    `owner_person_name`     varchar(64)   null comment '流程管理员姓名',

    `tenant_id`      bigint        not null default 0 comment '租户',

    `feature`        bigint unsigned not null default 0 comment '特性标识。bit 位：SYSTEM_ONLY(1)',
    `ext`            json          null comment '额外信息, 使用json便于查询',
    `creator_id`     bigint        not null comment '创建者id',
    `creator`        varchar(64)   not null comment '创建者',
    `create_time`    datetime(3)   not null default current_timestamp(3),
    `modifier_id`    bigint        null comment '更新者id',
    `modifier`       varchar(64)   null comment '更新者',
    `modify_time`    datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_template_code` (`code`, `tenant_id`),
    KEY             `idx_flow_template_category_id` (`category_id`),
    KEY             `idx_flow_template_form_id` (`form_id`)
) comment = '审批流程定义';

-- 流程分类（树形）
create table `flow_template_category`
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
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_template_category_code` (`code`, `tenant_id`),
    KEY           `idx_flow_template_category_parent_id` (`parent_id`)
) comment = '流程分类';

-- 工作组（用户组）：设计器「审批人规则 = 工作组」的数据来源
-- 组与成员由 flow 模块自行维护（不复用 iam 角色），运行期展开为 candidateUsers
create table `flow_work_group`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '工作组编码（租户内唯一，创建后不可修改）',
    `name`        varchar(128)  not null default '' comment '工作组名称',
    `description` varchar(512)  not null default '' comment '工作组说明',
    `priority`    int           not null default 0 comment '显示顺序（升序）',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint        not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_work_group_code` (`code`, `tenant_id`)
) comment = '工作组（审批人分组）';

-- 工作组成员（人员与工作组多对多；随主表 upsert 全量覆盖）
create table `flow_work_group_member`
(
    `id`          bigint unsigned primary key auto_increment,
    `group_id`    bigint unsigned not null default 0 comment '所属工作组ID（flow_work_group.id）',
    `person_id`     bigint          not null default 0 comment '成员人员ID（md_person.id）',
    `person_name`   varchar(128)    not null default '' comment '成员姓名快照',

    `tenant_id`   bigint          not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json            null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint          not null comment '创建者id',
    `creator`     varchar(64)     not null comment '创建者',
    `create_time` datetime(3)     not null default current_timestamp(3),
    `modifier_id` bigint          null comment '更新者id',
    `modifier`    varchar(64)     null comment '更新者',
    `modify_time` datetime(3)     not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_work_group_member_group_person` (`group_id`, `person_id`),
    KEY           `idx_flow_work_group_member_person_id` (`person_id`)
) comment = '工作组成员';

-- 流程实例（申请单）
-- 发起流程时启动 Flowable 流程实例，同时落库业务上下文（标题 / 表单数据快照 / 发起人 / 状态），
-- 供「我的申请」列表与详情查询；流程状态本身以 Flowable 引擎为准，本表 status 由服务端同步维护
create table `flow_instance`
(
    `id`                           bigint unsigned primary key auto_increment,
    `code`                         varchar(64)   not null default '' comment '申请单号（租户内唯一，系统生成）',
    `title`                        varchar(256)  not null default '' comment '申请标题',
    `template_id`                  bigint unsigned not null default 0 comment '流程模板ID',
    `template_code`                varchar(64)   not null default '' comment '流程编码（模板快照，模板改名不影响历史单）',
    `template_name`                varchar(128)  not null default '' comment '流程名称（模板快照）',
    `form_id`                      bigint unsigned null comment '发起时使用的表单ID',
    `flowable_process_instance_id` varchar(64)   not null default '' comment 'Flowable 流程实例ID',
    `flowable_def_id`              varchar(128)  null comment 'Flowable 流程定义ID',
    `form_data`                    json          null comment '表单数据快照（发起时提交的值，同时作为流程变量）',
    `applicant_person_id`                 bigint        not null comment '发起人ID',
    `applicant_person_name`               varchar(64)   not null comment '发起人姓名',
    `org_id`                       bigint        null comment '发起人机构ID',
    `org_name`                     varchar(128)  null comment '发起人机构名称',
    `status`                       varchar(16)   not null default 'RUNNING' comment '状态：RUNNING 审批中 / APPROVED 已通过 / REJECTED 已驳回 / CANCELLED 已撤销',
    `start_time`                   datetime(3)   not null default current_timestamp(3) comment '发起时间',
    `end_time`                     datetime(3)   null comment '结束时间（通过 / 驳回 / 撤销时回填）',

    `tenant_id`                    bigint        not null default 0 comment '租户',

    `feature`                      bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`                          json          null comment '额外信息, 使用json便于查询',
    `creator_id`                   bigint        not null comment '创建者id',
    `creator`                      varchar(64)   not null comment '创建者',
    `create_time`                  datetime(3)   not null default current_timestamp(3),
    `modifier_id`                  bigint        null comment '更新者id',
    `modifier`                     varchar(64)   null comment '更新者',
    `modify_time`                  datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_instance_code` (`code`, `tenant_id`),
    KEY                            `idx_flow_instance_template_id` (`template_id`),
    KEY                            `idx_flow_instance_applicant_person_id` (`applicant_person_id`),
    KEY                            `idx_flow_instance_status` (`status`),
    KEY                            `idx_flow_instance_process_instance_id` (`flowable_process_instance_id`)
) comment = '流程实例（申请单）';

-- 流程审批任务（办理记录）
-- 与 Flowable 任务一一对应：发起 / 每次审批后按引擎活跃任务同步生成，驱动「待办审批 / 已办」列表；
-- 审批办理（同意 / 驳回）只更新本表状态，不删除记录，作为审批流水留痕
-- 委托（代办）只改归属：owner_person_id 记录委托人、assignee_person_id 改为代办人；加签在同一 flowable_task_id
-- 下追加 PENDING 记录（sign_type 非空）并强制全员同意，不新增引擎任务
create table `flow_instance_task`
(
    `id`               bigint unsigned primary key auto_increment,
    `instance_id`      bigint unsigned not null default 0 comment '流程实例ID',
    `node_id`          varchar(64)   not null default '' comment '流程节点ID（Flowable taskDefinitionKey）',
    `node_name`        varchar(128)  not null default '' comment '流程节点名称',
    `flowable_task_id` varchar(64)   not null default '' comment 'Flowable 任务ID',
    `assignee_person_id`      bigint        null comment '审批人ID（公共待办为空，任一用户可签收办理）',
    `assignee_person_name`    varchar(64)   null comment '审批人姓名（办理时回填）',
    `status`           varchar(16)   not null default 'PENDING' comment '状态：PENDING 待审批 / DONE 已办理 / CANCELLED 已取消',
    `action`           varchar(16)   null comment '办理动作：APPROVED 同意 / REJECTED 驳回',
    `comment`          varchar(1024) not null default '' comment '审批意见',
    `deal_time`        datetime(3)   null comment '办理时间',
    `owner_person_id`         bigint        null comment '委托人ID（代办：任务原审批人；为空表示未委托）',
    `owner_person_name`       varchar(64)   null comment '委托人姓名',
    `delegate_time`    datetime(3)   null comment '委托时间',
    `sign_type`        varchar(16)   null comment '加签类型：BEFORE 前加签 / AFTER 后加签 / PARALLEL 并行加签（非空表示该记录由加签产生）',
    `sign_from_person_id`     bigint        null comment '加签发起人ID',
    `sign_from_person_name`   varchar(64)   null comment '加签发起人姓名',

    `tenant_id`        bigint        not null default 0 comment '租户',

    `feature`          bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`              json          null comment '额外信息, 使用json便于查询',
    `creator_id`       bigint        not null comment '创建者id',
    `creator`          varchar(64)   not null comment '创建者',
    `create_time`      datetime(3)   not null default current_timestamp(3),
    `modifier_id`      bigint        null comment '更新者id',
    `modifier`         varchar(64)   null comment '更新者',
    `modify_time`      datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY                `idx_flow_instance_task_instance_id` (`instance_id`),
    KEY                `idx_flow_instance_task_assignee_status` (`assignee_person_id`, `status`),
    KEY                `idx_flow_instance_task_flowable_task_id` (`flowable_task_id`),
    KEY                `idx_flow_instance_task_owner_status` (`owner_person_id`, `status`)
) comment = '流程审批任务';

-- 流程抄送记录（「抄送我的」）
-- 流程流经设计器中的抄送节点后，按节点配置的抄送人生成记录（抄送人不产生待办）；
-- 由发起 / 每次审批推进后的同步逻辑写入，按 (instance_id, node_id, cc_person_id) 幂等
create table `flow_instance_cc`
(
    `id`          bigint unsigned primary key auto_increment,
    `instance_id` bigint unsigned not null default 0 comment '流程实例ID',
    `node_id`     varchar(64)     not null default '' comment '抄送节点ID（BPMN 元素ID）',
    `node_name`   varchar(128)    not null default '' comment '抄送节点名称',
    `cc_person_id`  bigint          not null comment '抄送人ID（iam 人员ID）',

    `tenant_id`   bigint          not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json            null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint          not null comment '创建者id',
    `creator`     varchar(64)     not null comment '创建者',
    `create_time` datetime(3)     not null default current_timestamp(3),
    `modifier_id` bigint          null comment '更新者id',
    `modifier`    varchar(64)     null comment '更新者',
    `modify_time` datetime(3)     not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_instance_cc_node_person` (`instance_id`, `node_id`, `cc_person_id`, `tenant_id`),
    KEY           `idx_flow_instance_cc_cc_person_id` (`cc_person_id`),
    KEY           `idx_flow_instance_cc_instance_id` (`instance_id`)
) comment = '流程抄送记录';
