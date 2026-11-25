CREATE TABLE `member`
(
    `id`          bigint unsigned primary key auto_increment,
    `nickname`    VARCHAR(128) NOT NULL DEFAULT '' COMMENT '昵称',
    `phone`       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '手机号（加密存储）',
    `user_id`     bigint        NOT NULL DEFAULT 0 COMMENT '关联的用户账号ID（iam 侧用户，0 表示未关联）',
    `birthday`    date          null comment '生日',
    `tags`        json          null comment '会员标签（JSON 自由文本列表，如 ["VIP","活跃"]，全量替换）',
    `source`      VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '注册来源：WECHAT/APP/H5/WEB/ADMIN',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',
    `category_id` bigint        null comment '会员分类ID（member_category.id）',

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
    KEY `idx_member_category_id` (`category_id`),
    KEY `idx_member_source` (`source`),
    KEY `idx_member_status` (`status`)
) COMMENT ='会员（客户）。积分与余额已下沉到 member_account，本表不持有金额字段';

-- 会员分类（树形基础数据）：parent_id 指向上级、id_path 为含自身的祖先链（分号包裹），上级创建后不可修改
CREATE TABLE `member_category`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '分类编码（租户内唯一，后端生成，创建后不可变）',
    `name`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '分类名称',
    `parent_id`   bigint        null comment '上级分类ID，根节点为 NULL，创建后不可修改',
    `id_path`     varchar(512)  null comment '祖先 id 链（分号包裹、含自身），如 ;1;5;，由服务层维护',
    `priority`    int           NOT NULL DEFAULT 0 COMMENT '显示顺序（升序）',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_category_code` (`tenant_id`, `code`),
    KEY `idx_member_category_parent` (`parent_id`),
    KEY `idx_member_category_path` (`id_path`),
    KEY `idx_member_category_status` (`status`)
) COMMENT ='会员分类（树形基础数据，供会员主档按 category_id 归属）';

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
    `biz_unique_key`  VARCHAR(320) GENERATED ALWAYS AS (IF(`biz_no` = '', NULL, CONCAT(`account_id`, ':', `biz_type`, ':', `biz_no`, ':', `direction`))) STORED COMMENT '资金流水幂等键：空 bizNo 不参与唯一',
    `direction`       VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '交易方向：IN-进项 / OUT-出项',
    `amount`          DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '交易金额（恒为正数，方向由 direction 表达）',
    `before_snapshot` json          null comment '交易前金额快照 {total,available,frozen,cumulative}',
    `after_snapshot`  json          null comment '交易后金额快照 {total,available,frozen,cumulative}',
    `summary`         VARCHAR(256) NOT NULL DEFAULT '' COMMENT '摘要',
    `remark`          VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',
    `trans_time`      datetime(3)   not null comment '交易时间',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_account_trans_no` (`trans_no`),
    UNIQUE KEY `uk_member_account_trans_biz` (`biz_unique_key`),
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

-- 会员权益规则：定义「发什么权益 / 怎么发 / 能用几次 / 有效多久」；规则参数随 type 而异，全部放在 config JSON 中
CREATE TABLE `member_benefit_rule`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '规则编码（唯一，后端生成，创建后不可变）',
    `name`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '规则名称',
    `type`        VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '权益类型：当前仅 OFFLINE_SERVICE-线下服务次数（按次数核销的到店服务/自提交付；其它类型后续按需扩展）',
    `grant_type`  VARCHAR(16)  NOT NULL DEFAULT 'MANUAL' COMMENT '发放方式：MANUAL-手动发放 / AUTO-系统自动发放',
    `description` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '规则说明',
    `config`      json          null comment '规则配置（按 type 不同结构，如 {"serviceName":"到店服务","storeId":1}）',
    `valid_days`  int           NOT NULL DEFAULT 0 COMMENT '发放后有效天数（0 表示长期有效）',
    `use_limit`   int           NOT NULL DEFAULT 0 COMMENT '单个权益可使用次数上限（0 表示不限次数）',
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
    UNIQUE KEY `uk_member_benefit_rule_code` (`code`),
    KEY `idx_member_benefit_rule_type` (`type`),
    KEY `idx_member_benefit_rule_grant_type` (`grant_type`),
    KEY `idx_member_benefit_rule_status` (`status`)
) COMMENT ='会员权益规则（定义：发什么权益 / 怎么发 / 能用几次 / 有效多久）';

-- 会员权益：按规则发放给会员的权益实例；发放时固化规则快照，规则后续变更不追溯影响已发放权益
CREATE TABLE `member_benefit`
(
    `id`             bigint unsigned primary key auto_increment,
    `member_id`      bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID（member.id）',
    `rule_id`        bigint unsigned NOT NULL DEFAULT 0 COMMENT '权益规则ID（member_benefit_rule.id）',
    `code`           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '权益实例编码（唯一，后端生成，创建后不可变）',
    `name`           VARCHAR(128) NOT NULL DEFAULT '' COMMENT '权益名称快照（发放时取自规则）',
    `type`           VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '权益类型快照（member_benefit_rule.type）',
    `config`         json          null comment '权益配置快照（发放时取自规则，规则后续变更不追溯）',
    `source`         VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '发放来源：MANUAL-手动 / AUTO-系统自动 / ACTIVITY-活动赠送 / COMPENSATE-补偿发放',
    `source_no`      VARCHAR(128) NOT NULL DEFAULT '' COMMENT '来源单号（活动号/等级变更单号，便于发放幂等与追溯）',
    `status`         VARCHAR(16)  NOT NULL DEFAULT 'AVAILABLE' COMMENT '权益状态：AVAILABLE-可用 / FROZEN-已冻结 / EXHAUSTED-次数用尽 / EXPIRED-已过期 / CANCELED-已作废',
    `total_count`    int           NOT NULL DEFAULT 0 COMMENT '可使用总次数（0 表示不限次数）',
    `used_count`     int           NOT NULL DEFAULT 0 COMMENT '已使用次数',
    `effective_time` datetime(3)   null comment '生效时间',
    `expire_time`    datetime(3)   null comment '失效时间（null 表示长期有效）',
    `grant_time`     datetime(3)   not null comment '发放时间',
    `summary`        VARCHAR(256) NOT NULL DEFAULT '' COMMENT '摘要',
    `remark`         VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',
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
    UNIQUE KEY `uk_member_benefit_code` (`code`),
    KEY `idx_member_benefit_member` (`member_id`, `id`),
    KEY `idx_member_benefit_rule` (`rule_id`),
    KEY `idx_member_benefit_status` (`status`),
    KEY `idx_member_benefit_expire` (`expire_time`),
    KEY `idx_member_benefit_source` (`source`, `source_no`)
) COMMENT ='会员权益（按规则发放给会员的权益实例，规则快照固化）';

-- 优惠券模板：定义「发什么券 / 怎么发 / 门槛 / 有效期」；类型专属参数放 config JSON
CREATE TABLE `member_coupon_template`
(
    `id`              bigint unsigned primary key auto_increment,
    `code`            VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '模板编码（唯一，后端生成，创建后不可变）',
    `name`            VARCHAR(128) NOT NULL DEFAULT '' COMMENT '模板名称',
    `type`            VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '券类型：FIXED_AMOUNT-固定金额券 / DISCOUNT-折扣券；其它类型后续按需扩展',
    `grant_type`      VARCHAR(16)  NOT NULL DEFAULT 'MANUAL' COMMENT '发放方式：MANUAL-后台发放 / AUTO-系统自动发放 / CLAIM-会员主动领取',
    `description`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '模板说明',
    `config`          json          null comment '类型专属配置（按 type 不同结构，如 {"amount":20,"minOrderAmount":100}）',
    `total_count`     int           NOT NULL DEFAULT 0 COMMENT '发行总量（0 表示不限）',
    `issued_count`    int           NOT NULL DEFAULT 0 COMMENT '已发放数量（发放时累加，不允许直接修改）',
    `per_member_limit` int          NOT NULL DEFAULT 0 COMMENT '单个会员限领数量（0 表示不限）',
    `valid_days`      int           NOT NULL DEFAULT 0 COMMENT '发放后有效天数（0 表示长期有效）',
    `grant_start_time` datetime(3)  null comment '可发放开始时间（null 表示不限）',
    `grant_end_time`   datetime(3)  null comment '可发放结束时间（null 表示不限）',
    `status`          VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`          bigint        null comment '所属组织ID',
    `org_name`        varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_coupon_template_code` (`code`),
    KEY `idx_member_coupon_template_type` (`type`),
    KEY `idx_member_coupon_template_grant_type` (`grant_type`),
    KEY `idx_member_coupon_template_status` (`status`),
    KEY `idx_member_coupon_template_grant_time` (`grant_start_time`, `grant_end_time`)
) COMMENT ='会员优惠券模板（定义发什么券 / 怎么发 / 门槛 / 有效期）';

-- 会员优惠券：按模板发放给会员的券实例；发放时固化模板快照，模板后续变更不追溯影响已发放券
CREATE TABLE `member_coupon`
(
    `id`             bigint unsigned primary key auto_increment,
    `member_id`      bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID（member.id）',
    `template_id`    bigint unsigned NOT NULL DEFAULT 0 COMMENT '券模板ID（member_coupon_template.id）',
    `code`           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '券码（唯一，后端生成，创建后不可变；可作为核销码）',
    `name`           VARCHAR(128) NOT NULL DEFAULT '' COMMENT '券名称快照（发放时取自模板）',
    `type`           VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '券类型快照（member_coupon_template.type，按枚举名入库）',
    `config`         json          null comment '券配置快照（发放时取自模板，模板后续变更不追溯）',
    `source`         VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '发放来源：MANUAL-后台发放 / AUTO-系统自动 / ACTIVITY-活动赠送 / CLAIM-会员领取 / COMPENSATE-补偿发放',
    `source_no`      VARCHAR(128) NOT NULL DEFAULT '' COMMENT '来源单号（活动号/领取单号/订单号，便于发放幂等与追溯）',
    `status`         VARCHAR(16)  NOT NULL DEFAULT 'AVAILABLE' COMMENT '券状态：AVAILABLE-可用 / FROZEN-已冻结 / USED-已使用 / EXPIRED-已过期 / CANCELED-已作废',
    `effective_time` datetime(3)   null comment '生效时间',
    `expire_time`    datetime(3)   null comment '失效时间（null 表示长期有效）',
    `grant_time`     datetime(3)   not null comment '发放时间',
    `use_time`       datetime(3)   null comment '核销时间（未使用为 null）',
    `order_no`       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '核销关联订单号（未使用为空）',
    `summary`        VARCHAR(256) NOT NULL DEFAULT '' COMMENT '摘要',
    `remark`         VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',
    `org_id`         bigint        null comment '所属组织ID',
    `org_name`       varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_member_coupon_code` (`code`),
    KEY `idx_member_coupon_member` (`member_id`, `id`),
    KEY `idx_member_coupon_template` (`template_id`),
    KEY `idx_member_coupon_status` (`status`),
    KEY `idx_member_coupon_expire` (`expire_time`),
    KEY `idx_member_coupon_source` (`source`, `source_no`),
    KEY `idx_member_coupon_order` (`order_no`)
) COMMENT ='会员优惠券（按模板发放给会员的券实例，模板快照固化）';

-- 会员领域通用操作日志：append-only，ref_type + ref_id 归属到领域内任意业务对象，目前接入会员权益与优惠券（member_benefit / member_coupon[_template]）。
-- 按 zz-persistence.mdc 的 append-only 规范：继承 InsertEntity，无 tenant_id（可见性由已隔离的父表间接决定），
-- 不建 modifier* 列、代码也不写 setModifier；与 member.sql 中历史流水表保留 modifier 列的写法不同，属已登记的规范例外。
CREATE TABLE `member_log`
(
    `id`          bigint unsigned primary key auto_increment,
    `ref_type`    varchar(24)   not null default '' comment '归属对象类型：BENEFIT-会员权益 / COUPON_TEMPLATE-优惠券模板 / COUPON-会员优惠券（后续 MEMBER/ACCOUNT/BENEFIT_RULE 等在此扩展）',
    `ref_id`      bigint unsigned not null default 0 comment '归属对象ID（如 member_benefit.id / member_coupon.id）',
    `ref_no`      varchar(64)   not null default '' comment '归属对象业务编码（冗余，如 member_benefit.code / member_coupon.code，便于按编码追溯）',
    `event_id`    varchar(64)   null comment '幂等键：事件驱动写 MQ eventId / 业务动作用前缀业务单号（核销为 USE:<bizNo>）；非幂等来源为 null，NULL 不参与唯一约束',
    `member_id`   bigint unsigned not null default 0 comment '关联会员ID（冗余，便于按会员检索其全部领域日志；非会员维度日志填 0）',
    `action`      varchar(24)   not null default '' comment '操作类型：CREATE-创建/发放 / UPDATE-变更 / STATUS_CHANGE-状态变更 / USE-核销/使用 / DELETE-删除',
    `from_status` varchar(24)   null comment '变更前状态（各归属对象自身状态枚举名；非状态类操作为空）',
    `to_status`   varchar(24)   null comment '变更后状态（各归属对象自身状态枚举名；非状态类操作为空）',
    `content`     varchar(512)  not null default '' comment '日志摘要',
    `log_time`    datetime(3)   not null comment '日志时间',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id（操作人id）',
    `creator`     varchar(64)   not null comment '创建者（操作人）',
    `create_time` datetime(3)   not null default current_timestamp(3),
    UNIQUE KEY `uk_member_log_event_id` (`event_id`),
    KEY `idx_member_log_ref` (`ref_type`, `ref_id`, `id`),
    KEY `idx_member_log_member` (`member_id`, `id`),
    KEY `idx_member_log_no` (`ref_no`),
    KEY `idx_member_log_action` (`action`, `id`),
    KEY `idx_member_log_time` (`log_time`)
) COMMENT ='会员领域通用操作日志（append-only，按 ref_type + ref_id 归属）';

-- 初始化：订单自提 / 到店核销履约所需的默认「线下服务次数」规则（幂等，可重复执行）。
-- 每份权益默认可核销 1 次、发放后 30 天有效；运营可新增同类型规则，履约按 id 取第一条启用规则。
-- 核销留痕与幂等复用 member_log：action=USE、event_id='USE:<bizNo>'，不另建核销流水表。
INSERT INTO `member_benefit_rule`
    (`code`, `name`, `type`, `grant_type`, `description`, `config`, `valid_days`, `use_limit`, `status`, `creator_id`, `creator`)
SELECT 'BRSERVICE0', '到店服务次数', 'OFFLINE_SERVICE', 'AUTO',
       '门店自提 / 到店核销订单履约发放的线下服务次数权益', '{"serviceName":"到店服务"}', 30, 1, 'ENABLE', 0, '系统'
WHERE NOT EXISTS (SELECT 1 FROM `member_benefit_rule` WHERE `code` = 'BRSERVICE0');

-- 存量库升级（全新环境无需执行）：
-- 1) member_benefit_rule / member_benefit / member_coupon_template / member_coupon / member_log 均为新增表，
--    把上面的 CREATE TABLE 改成 CREATE TABLE IF NOT EXISTS 后执行即可，无需回填数据。
-- 2) 存量库必须执行上面那条 INSERT ... WHERE NOT EXISTS 初始化默认规则（BRSERVICE0），
--    否则自提 / 核销订单履约会因找不到 OFFLINE_SERVICE 规则而失败。
-- 3) 权益类型已精简为 OFFLINE_SERVICE 一种：type 为 varchar，旧枚举名无法再反序列化，
--    旧类型规则数据需先归档，再按业务选择「改类型」或「删除」（二选一，执行前确认影响）：
-- update `member_benefit_rule` set `type`='OFFLINE_SERVICE', `config`='{"serviceName":"到店服务"}'
--   where `type` in ('DISCOUNT','FREE_SHIPPING','POINT_MULTIPLIER','BIRTHDAY_GIFT','VERIFY_VOUCHER');
-- delete from `member_benefit_rule`
--   where `type` in ('DISCOUNT','FREE_SHIPPING','POINT_MULTIPLIER','BIRTHDAY_GIFT','VERIFY_VOUCHER');
--    若已按上一版插入过 BRVERIFY0，执行：delete from `member_benefit_rule` where `code`='BRVERIFY0';
--    member_benefit.type 是发放时的字符串快照，旧权益实例仍可正常核销，无需处理。
-- 4) 核销留痕与幂等复用 member_log 的 event_id 唯一键（USE:<bizNo> 前缀），无新增表、无列变更。
-- 5) 若已按上一版建过 member_log（无 event_id 列），需补列与唯一键：
-- alter table `member_log`
--     add column `event_id` varchar(64) null comment '来源事件ID / 业务幂等键（事件驱动写入时填，核销写 USE:<bizNo>；NULL 不参与唯一约束）' after `ref_no`,
--     add unique key `uk_member_log_event_id` (`event_id`);
-- 6) 会员分类：存量库执行上方 member_category 的 CREATE TABLE，并给会员主档补分类列与索引
--    历史会员 category_id 为 NULL（表示未分类），无需回填：
-- alter table `member`
--     add column `category_id` bigint null comment '会员分类ID（member_category.id）' after `org_name`,
--     add key `idx_member_category_id` (`category_id`);
-- 7) 优惠券：member_coupon_template / member_coupon 为新增表，无存量列变更；
--    存量库执行上方两张表的 CREATE TABLE IF NOT EXISTS 即可，无数据回填。
--    券核销留痕复用 member_log 的 event_id 唯一键（USE:<bizNo>），不另建核销流水表。
