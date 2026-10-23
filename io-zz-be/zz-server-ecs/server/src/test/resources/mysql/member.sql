CREATE TABLE `member`
(
    `id`          bigint unsigned primary key auto_increment,
    `nickname`    VARCHAR(128) NOT NULL DEFAULT '' COMMENT '昵称',
    `phone`       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '手机号（加密存储）',
    `level`       INT          NOT NULL DEFAULT 0 COMMENT '会员等级（0 表示普通会员）',
    `points`      INT          NOT NULL DEFAULT 0 COMMENT '积分',
    `balance`     DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '账户余额',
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
    KEY `idx_member_status` (`status`)
) COMMENT ='会员（客户）';
