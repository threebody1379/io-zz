create table `demo`
(
    `id`          bigint unsigned primary key auto_increment,
    `s_value`     varchar(16) not null default '' comment '测试数据',


    `tenant_id`   bigint not null default 0 comment '租户',
    `org_id`      bigint(20)      NOT NULL default 0 comment '所属机构id',
    `org_name`    varchar(32) NOT NULL default '' comment '所属机构名称',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint      not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3)
) comment 'Demo';

create table `demo_item`
(
    `id`          bigint unsigned primary key auto_increment,
    `demo_id`     bigint unsigned not null default 0 comment 'demoId',
    `item_value`  varchar(16) not null default '' comment '测试数据',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint      not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3)
) comment 'DemoItem';