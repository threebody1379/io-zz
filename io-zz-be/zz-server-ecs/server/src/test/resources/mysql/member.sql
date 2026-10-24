CREATE TABLE `member`
(
    `id`          bigint unsigned primary key auto_increment,
    `nickname`    VARCHAR(128) NOT NULL DEFAULT '' COMMENT '昵称',
    `phone`       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '手机号（加密存储）',
    `user_id`     bigint        NOT NULL DEFAULT 0 COMMENT '关联的用户账号ID（uc 侧用户，0 表示未关联）',
    `birthday`    date          null comment '生日',
    `tags`        json          null comment '会员标签（JSON 自由文本列表，如 ["VIP","活跃"]，全量替换）',
    `source`      VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '注册来源：WECHAT/APP/H5/WEB/ADMIN',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_member_nickname` (`nickname`),
    KEY `idx_member_phone` (`phone`),
    KEY `idx_member_user_id` (`user_id`),
    KEY `idx_member_source` (`source`),
    KEY `idx_member_status` (`status`)
) COMMENT ='会员（客户）。积分与余额已下沉到 member_account，本表不持有金额字段';

-- 会员积分获取规则（挂在积分账户下）：规则参数随 type 而异，全部放在 config JSON 中，新增配置项不需要改表结构
CREATE TABLE `member_account_point_rule`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '规则编码（唯一）',
    `name`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '规则名称',
    `direction`   VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '积分方向：EARN-获得 / CONSUME-消耗',
    `type`        VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '规则类型：CONSUMPTION-消费 / CHECKIN-签到 / DEDUCT-抵扣',
    `description` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '规则说明',
    `config`      json          null comment '规则配置（按 type 不同结构，如 {"spendAmount":10,"earnPoints":1}）',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_account_point_rule_code` (`code`),
    KEY `idx_member_account_point_rule_direction` (`direction`),
    KEY `idx_member_account_point_rule_type` (`type`),
    KEY `idx_member_account_point_rule_status` (`status`)
) COMMENT ='会员积分规则（获得/消耗）';

-- 会员账户：每个会员拥有积分账户与余额账户；金额只能通过账户交易变更，不变量 total = available + frozen
CREATE TABLE `member_account`
(
    `id`               bigint unsigned primary key auto_increment,
    `member_id`        bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID',
    `type`             VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '账户类型：POINTS-积分账户 / BALANCE-余额账户',
    `name`             VARCHAR(128) NOT NULL DEFAULT '' COMMENT '账户名称',
    `total_amount`     DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '总金额（= 可用金额 + 冻结金额）',
    `frozen_amount`    DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '冻结金额',
    `available_amount` DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '可用金额',
    `cumulative_amount` DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '累计入账金额（只增不减，扣减不冲减）',
    `status`           VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_account_member_type` (`member_id`, `type`),
    KEY `idx_member_account_member_id` (`member_id`),
    KEY `idx_member_account_status` (`status`)
) COMMENT ='会员账户（积分账户/余额账户）';

-- 会员账户流水：只追加不修改，direction 区分进项（IN）/ 出项（OUT）
CREATE TABLE `member_account_trans`
(
    `id`              bigint unsigned primary key auto_increment,
    `member_id`       bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID',
    `account_id`      bigint unsigned NOT NULL DEFAULT 0 COMMENT '账户ID',
    `trans_no`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '交易流水号（唯一）',
    `biz_type`        VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '业务类型：CHECKIN/CONSUMPTION/SUBTRACT/REFUND/ADJUST',
    `biz_no`          VARCHAR(128) NOT NULL DEFAULT '' COMMENT '业务单号（如签到记录号、订单号）',
    `direction`       VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '交易方向：IN-进项 / OUT-出项',
    `amount`          DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '交易金额（恒为正数，方向由 direction 表达）',
    `before_snapshot` json          null comment '交易前金额快照 {total,available,frozen,cumulative}',
    `after_snapshot`  json          null comment '交易后金额快照 {total,available,frozen,cumulative}',
    `summary`         VARCHAR(256) NOT NULL DEFAULT '' COMMENT '摘要',
    `remark`          VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',
    `trans_time`      datetime(3)   not null comment '交易时间',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_account_trans_no` (`trans_no`),
    KEY `idx_member_account_trans_account` (`account_id`, `id`),
    KEY `idx_member_account_trans_member` (`member_id`, `id`),
    KEY `idx_member_account_trans_biz` (`account_id`, `biz_type`, `biz_no`)
) COMMENT ='会员账户流水';

-- 会员账户冻结记录：冻结 -> 扣减（SUCCESS）/ 取消（CANCELED）两态终结
CREATE TABLE `member_account_freeze`
(
    `id`         bigint unsigned primary key auto_increment,
    `member_id`  bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID',
    `account_id` bigint unsigned NOT NULL DEFAULT 0 COMMENT '账户ID',
    `freeze_no`  VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '冻结单号（唯一）',
    `trans_no`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '关联交易流水号',
    `biz_type`   VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '业务类型：CHECKIN/CONSUMPTION/SUBTRACT/REFUND/ADJUST',
    `biz_no`     VARCHAR(128) NOT NULL DEFAULT '' COMMENT '业务单号',
    `amount`     DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '冻结金额',
    `status`     VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '冻结状态：FREEZING-冻结中 / CANCELED-已取消 / SUCCESS-已完成',
    `summary`    VARCHAR(256) NOT NULL DEFAULT '' COMMENT '摘要',
    `remark`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',
    `trans_time` datetime(3)   not null comment '冻结/操作时间',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_account_freeze_no` (`freeze_no`),
    KEY `idx_member_account_freeze_account` (`account_id`, `id`),
    KEY `idx_member_account_freeze_biz` (`account_id`, `biz_type`, `biz_no`, `status`)
) COMMENT ='会员账户冻结记录';


-- 会员收货地址：默认地址唯一（feature 位 DEFAULT，设置默认时清掉该会员其它地址的默认位）
CREATE TABLE `member_address`
(
    `id`             bigint unsigned primary key auto_increment,
    `member_id`      bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID',
    `receiver_name`  VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '收货人',
    `receiver_phone` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '收货电话（加密存储）',
    `province`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '省',
    `province_code`  VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '省编码（region.code）',
    `city`           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '市',
    `city_code`      VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '市编码（region.code）',
    `district`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '区/县',
    `district_code`  VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '区/县编码（region.code）',
    `town`           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '镇/乡/街道（选填）',
    `town_code`      VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '镇编码（region.code，选填）',
    `detail`         VARCHAR(256) NOT NULL DEFAULT '' COMMENT '详细地址',
    `status`         VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_member_address_member` (`member_id`, `id`),
    KEY `idx_member_address_status` (`status`)
) COMMENT ='会员收货地址';

-- 会员发票抬头：默认抬头唯一（feature 位 DEFAULT）；单位抬头必须填纳税人识别号
CREATE TABLE `member_invoice_title`
(
    `id`         bigint unsigned primary key auto_increment,
    `member_id`  bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID',
    `type`       VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '抬头类型：PERSONAL-个人 / COMPANY-单位',
    `title`      VARCHAR(128) NOT NULL DEFAULT '' COMMENT '抬头名称（个人姓名或单位名称）',
    `tax_no`     VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '纳税人识别号（单位必填）',
    `status`     VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_member_invoice_title_member` (`member_id`, `id`),
    KEY `idx_member_invoice_title_status` (`status`)
) COMMENT ='会员发票抬头';
