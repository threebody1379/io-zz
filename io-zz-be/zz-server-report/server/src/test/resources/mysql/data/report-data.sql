-- 内置示例：报表分类与报表定义，不依赖业务数据源，用于验证润乾引擎是否接通
-- 分类为动态维护的树形数据，示例中固定 id 便于 http 用例直接引用
insert into `report_category`
    (`id`, `code`, `name`, `parent_id`, `id_path`, `priority`, `status`,
     `tenant_id`, `feature`, `ext`, `creator_id`, `creator`, `create_time`, `modifier_id`, `modifier`, `modify_time`)
values
    (1, 'DEMO', '示例报表', NULL, '', 1, 'ENABLE',
     1, 0, NULL, 1, 'system', '2026-11-10 00:00:00.000', 1, 'system', '2026-11-10 00:00:00.000'),
    (2, 'ORDER', '订单分析', NULL, '', 2, 'ENABLE',
     1, 0, NULL, 1, 'system', '2026-11-10 00:00:00.000', 1, 'system', '2026-11-10 00:00:00.000'),
    (3, 'ORDER_DETAIL', '订单明细', 2, '2', 1, 'ENABLE',
     1, 0, NULL, 1, 'system', '2026-11-10 00:00:00.000', 1, 'system', '2026-11-10 00:00:00.000');

insert into `report_dataset`
    (`id`, `code`, `name`, `category_id`, `data_source`, `dsl`, `spl`, `param_def`, `description`, `status`, `priority`,
     `tenant_id`, `feature`, `ext`, `creator_id`, `creator`, `create_time`, `modifier_id`, `modifier`, `modify_time`)
values
    (1, 'demo_spl', 'SPL 计算示例', 1, '', NULL, '=to(1,10).new(~:id, ~*~:square)', NULL,
     '输出 1~10 的序号与平方，用于验证 SPL 计算引擎', 'ENABLE', 1,
     1, 0, NULL, 1, 'system', '2026-11-10 00:00:00.000', 1, 'system', '2026-11-10 00:00:00.000');

insert into `report_def`
    (`code`, `name`, `category_id`, `mode`, `dataset_id`, `view_config`, `description`, `status`, `priority`,
     `tenant_id`, `feature`, `ext`, `creator_id`, `creator`, `create_time`, `modifier_id`, `modifier`, `modify_time`)
values
    ('demo_spl', 'SPL 计算示例', 1, 'LIST', 1, NULL,
     '引用 demo_spl 数据集，用于验证 SPL 计算引擎', 'ENABLE', 1,
     1, 0, NULL, 1, 'system', '2026-11-10 00:00:00.000', 1, 'system', '2026-11-10 00:00:00.000');
