-- WMS 建表脚本（全新环境初始化基线；服务尚未发布，暂不含存量迁移语句）
-- 领域模型见 io-zz-be/zz-server-wms/server/src/main/java/io/zz/wms/ 下各业务 domain 包：
--   core.domain（仓储主数据 + 库存核心）/ inbound.domain / outbound.domain / transfer.domain / quality.domain / stocktake.domain
--   wms_warehouse     仓库主档（父对象，code 租户内唯一，status 启停）
--   wms_zone          库区主档（仓库内 code 唯一，仓库 → 库区 → 库位三级归属）
--   wms_location      库位主档（仓库内 code 唯一，归属库区；warehouse_id 创建后不可变，每仓库一个 STAGING 暂存位）
--   wms_lpn           LPN 库存单元（仓库 / 库位 / SKU / 批次 / 效期 / 数量的物理明细真源）
--   wms_stock_policy  库存策略（仓库 + SKU 的安全库存配置，唯一的该粒度数据）
--   wms_stock_freeze  库存冻结单（LPN 内部分数量冻结，同一 LPN 可多笔叠加）
-- 单据层（薄单据：头表只记单据级信息，明细只记计划 + 作业进度，库存真源始终在 LPN / 流水）
--   wms_inbound_order / wms_inbound_item   入库单（采购 / 退供 / 客户退货；调拨移入由 transfer_order 驱动，不建入库单）
--   wms_outbound_order / wms_outbound_item 出库单（销售 / 领料；调拨移出由 transfer_order 驱动，不建出库单）
--   wms_transfer_order / wms_transfer_item 调拨单（仅跨仓货权转移，含在途与双方确认）
-- 作业层
--   wms_wave / wms_wave_item  波次（出库拣货分组调度，不持有库存）
--   wms_pick_task             拣货任务（库位 + LPN + SKU 的作业单元）
--   wms_check_task            复核任务（发货前复核）
--   wms_quality_task          质检任务（驱动冻结单，不持有冻结真值）
--   wms_quality_inspection    检验记录（每轮一条 append-only，结论/数量真值所在，无 tenant_id，经父任务隔离）
--   wms_quality_disposition   不合格处置记录（复检/让步/挑选/退货/报废/返工 + 审批回写，无 tenant_id，经父任务隔离）
--   wms_stock_check / wms_stock_check_item 盘点单（账面实时查 LPN，差异走 ADJUST）
--   wms_stock_record  出入库流水（append-only，库存变动唯一审计入口，也是单据 / 任务的执行明细）
--   wms_log           通用变更日志（append-only，记录主数据 / 单据 / 任务的字段级变更，不含库存数量变动）
-- LPN 口径：一个 LPN 只装一种 SKU、一个批次，不混装、不嵌套；同一 SKU 可有多个不同批次 / 效期的 LPN，
--          拣货按 FEFO 选型（走 idx_wms_lpn_tenant_wh_sku_expiry）；
--          库位转移只改 LPN.location_id 不改数量；在途 / 未上架 LPN 上架走 PUTAWAY 流水，源库位可空。
-- 冻结口径：一张冻结单对应一个 LPN 的一笔部分冻结；wms_lpn.frozen_qty =
--          sum(wms_stock_freeze.freeze_qty - released_qty)（未全部释放的冻结单），支持部分解冻多笔叠加。
--
-- SKU 口径：sku_id 一律指向 MDM 的 md_sku.id，不复用 ECS goods_sku；不建跨库外键，
--          sku_code / sku_name / warehouse_name / location_code 均为写入时快照，仅用于展示与检索。
-- 数量不变量：LPN 是库存数量的唯一真源，不设仓库 / SKU 物理台账；仓库级库存按需聚合 LPN 查询。
--   1) available_qty + locked_qty + frozen_qty = total_qty（LPN 上由 CHECK + 服务层双重保证）
--   2) 冻结/解冻在 available ↔ frozen 间转换，total 不变；冻结库存不可被占用或出库
--   3) wms_lpn.frozen_qty = 该 LPN 未全部释放冻结单的 (freeze_qty - released_qty) 之和
--   4) 同一 LPN 有效冻结之和 <= total_qty - locked_qty；新增冻结量 <= 当前 available_qty；
--      已锁定 / 已冻结部分不可重复冻结（不是「有效冻结之和 <= available_qty」）
--   5) 库存变动走 version CAS，冲突直接拒绝；事务顺序固定为「冻结单 → CAS 更新 LPN → 流水」，同事务原子提交
--   6) 整 LPN 不可用通过 freeze_qty = total_qty 的冻结单表达，不另设库存状态字段
--   7) wms_lpn.frozen_qty 是查询缓存，真源为冻结单；对账差异先分类：纯缓存漂移由对账任务以冻结单为真源
--      只修正 frozen_qty 并写审计日志（不生成流水）；冻结单本身错误才走 FREEZE / UNFREEZE 补单。
--      禁止业务代码直接 update 数量，禁止用 ADJUST 修复冻结差异。
--   8) 流水的变动前后数量收敛到 quantity_snapshot JSON，仅审计记录不查询，
--      其中 wh.* 仓库级快照仅供审计/报表，禁止用于分配/扣减/冻结判断
--   9) 薄单据：单据头只记单据级信息，明细只记计划 + 作业进度（非库存余额）；
--      已执行量 / 进度一律按 wms_stock_record(source_type / source_id / source_item_id) 聚合，禁止直接改单据数量。
--  10) 盘盈 / 盘亏不建入 / 出库单，走盘点单 + ADJUST；同仓移位不建调拨单，直接 LOCATION_MOVE 流水。
--  11) 跨仓调拨只用 transfer_order 驱动两端流水，不再生成 inbound / outbound 单，防止货权双真源。
--  12) 质检任务只驱动 FREEZE / UNFREEZE，冻结数量真值始终在 wms_stock_freeze。
-- 并发：同库位高频上架需加库位维度锁（分布式锁或库位乐观锁），否则容量校验会超容；低频人工上架可仅业务层校验。
--
-- 隔离与审计：21 张表中 15 张建 tenant_id 并继承租户基类；6 张不建 tenant_id
--   （inbound_item / outbound_item / transfer_item / wave_item / stock_check_item 继承 UpsertEntity；
--     wms_log 继承 InsertEntity，靠 ref_type + ref_id 间接隔离）。
--   wms_stock_record 为 append-only，继承 InsertTenantEntity，不建 modifier_id/modifier/modify_time；
--   wms_log 同为 append-only，继承 InsertEntity，不建 modifier_id/modifier/modify_time。
--   无 tenant_id 的子表与 wms_log 以自身为入口查询前必须先经父表确认归属，防止越权；其余租户表含完整审计列。
-- 0/1 语义统一用基类 feature 位维护，首期无已登记位。
--
-- 编码：仓库 / 库区 / 库位 / LPN / 冻结单 / 各单据与任务 / 流水单号在未传时由 infra 发号器生成（SeqnoClient），
--       需先在 infra 库的 seqno_scene 配置以下场景（owner 建议 wms-server）：
--         WMS_WAREHOUSE      pattern=WHS${seq:6}  reset_type=NONE
--         WMS_ZONE           pattern=WHZ${seq:6}  reset_type=NONE
--         WMS_LOCATION       pattern=WHL${seq:6}  reset_type=NONE
--         WMS_LPN            pattern=WLP${seq:6}  reset_type=NONE
--         WMS_STOCK_FREEZE   pattern=WHF${seq:6}  reset_type=NONE
--         WMS_INBOUND_ORDER  pattern=IBO${seq:8}  reset_type=NONE
--         WMS_OUTBOUND_ORDER pattern=OBO${seq:8}  reset_type=NONE
--         WMS_TRANSFER_ORDER pattern=TFO${seq:8}  reset_type=NONE
--         WMS_WAVE           pattern=WAV${seq:8}  reset_type=NONE
--         WMS_PICK_TASK      pattern=PKT${seq:8}  reset_type=NONE
--         WMS_CHECK_TASK     pattern=CKT${seq:8}  reset_type=NONE
--         WMS_QUALITY_TASK   pattern=QCT${seq:8}  reset_type=NONE
--         WMS_STOCK_CHECK    pattern=SCK${seq:8}  reset_type=NONE
--         WMS_STOCK_RECORD   pattern=WHSR${seq:6} reset_type=NONE
--
-- 敏感字段加密（@EncryptField，确定性密文，列宽按约 2 倍预留，只支持 = / IN 等值检索，不纳入 keyword）：
--   wms_warehouse.contact_phone
--   wms_outbound_order.consignee_phone

CREATE TABLE `wms_warehouse`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null default '' comment '仓库编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`          varchar(128)  not null default '' comment '仓库名称',
    `type`          varchar(16)   not null default 'SELF' comment '仓库类型：SELF 自有 / THIRD_PARTY 第三方 / STORE 门店仓',
    `province`      varchar(64)   not null default '' comment '省',
    `city`          varchar(64)   not null default '' comment '市',
    `district`      varchar(64)   not null default '' comment '区/县',
    `address`       varchar(512)  not null default '' comment '详细地址',
    `contact_name`  varchar(64)   not null default '' comment '联系人',
    `contact_phone` varchar(128)  not null default '' comment '联系电话（加密存储，密文预留长度）',
    `remark`        varchar(512)  null default null comment '备注',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`       int unsigned  not null default 0 comment '乐观锁版本号',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_warehouse_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_warehouse_tenant_type` (`tenant_id`, `type`),
    KEY `idx_wms_warehouse_tenant_status` (`tenant_id`, `status`)
) COMMENT ='仓库主档（库区 / 库位 / LPN 的父对象）';

CREATE TABLE `wms_zone`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)     not null default '' comment '库区编码（仓库内唯一，创建后不可变，缺省由发号器生成）',
    `name`          varchar(128)    not null default '' comment '库区名称',
    `warehouse_id`  bigint unsigned not null comment '所属仓库 wms_warehouse.id（创建后不可修改）',
    `warehouse_name` varchar(128)   not null default '' comment '仓库名称（写入时冗余快照）',
    `remark`        varchar(512)    null default null comment '备注',
    `status`        varchar(16)     not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`       int unsigned    not null default 0 comment '乐观锁版本号',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_zone_tenant_wh_code` (`tenant_id`, `warehouse_id`, `code`),
    KEY `idx_wms_zone_tenant_wh` (`tenant_id`, `warehouse_id`),
    KEY `idx_wms_zone_tenant_status` (`tenant_id`, `status`)
) COMMENT ='库区主档（仓库下的物理分区，库位的上级分组；不持有库存数量）';

CREATE TABLE `wms_location`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)     not null default '' comment '库位编码（仓库内唯一，创建后不可变，缺省由发号器生成）',
    `name`          varchar(128)    not null default '' comment '库位名称',
    `warehouse_id`  bigint unsigned not null comment '所属仓库 wms_warehouse.id（创建后不可修改）',
    `warehouse_name` varchar(128)   not null default '' comment '仓库名称（写入时冗余快照）',
    `type`          varchar(16)     not null default 'NORMAL' comment '库位类型：NORMAL 普通 / STAGING 收货暂存 / DEFECTIVE 不良品 / RETURN 退货',
    `zone_id`       bigint unsigned null default null comment '所属库区 wms_zone.id（其 warehouse_id 必须与本库位一致，服务层校验）',
    `zone_code`     varchar(64)     not null default '' comment '库区编码（写入时冗余快照）',
    `zone_name`     varchar(128)    not null default '' comment '库区名称（写入时冗余快照）',
    `aisle`         varchar(64)     not null default '' comment '巷道',
    `rack`          varchar(64)     not null default '' comment '货架',
    `level`         varchar(64)     not null default '' comment '层',
    `capacity_qty`    decimal(18, 3) null default null comment '容量上限（件数），NULL / 0 表示不限，由服务层校验入库不超容',
    `capacity_weight` decimal(18, 3) null default null comment '承重上限（kg），NULL / 0 表示不限',
    `capacity_volume` decimal(18, 3) null default null comment '容积上限（cm³，与 md_material.volume 同单位），NULL / 0 表示不限；已用容积由 LPN 汇总，不在主档重复维护',
    `remark`        varchar(512)    null default null comment '备注',
    `status`        varchar(16)     not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`       int unsigned    not null default 0 comment '乐观锁版本号',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_location_tenant_wh_code` (`tenant_id`, `warehouse_id`, `code`),
    KEY `idx_wms_location_tenant_wh` (`tenant_id`, `warehouse_id`),
    KEY `idx_wms_location_tenant_zone` (`tenant_id`, `zone_id`),
    KEY `idx_wms_location_tenant_status` (`tenant_id`, `status`)
) COMMENT ='库位主档（仓库下的物理存放位置）';

CREATE TABLE `wms_stock_policy`
(
    `id`              bigint unsigned primary key auto_increment,
    `warehouse_id`    bigint unsigned not null comment '仓库 wms_warehouse.id',
    `warehouse_name`  varchar(128)    not null default '' comment '仓库名称（写入时冗余快照）',
    `sku_id`          bigint unsigned not null comment 'MDM 物料 SKU md_sku.id',
    `sku_code`        varchar(64)     not null default '' comment 'SKU 编码（写入时冗余快照）',
    `sku_name`        varchar(255)    not null default '' comment 'SKU 名称（写入时冗余快照）',
    `safety_stock`    decimal(18, 3)  not null default 0.000 comment '安全库存，用于缺货预警（与 LPN 聚合结果比较）',
    `remark`          varchar(512)    null default null comment '备注',
    `version`         int unsigned    not null default 0 comment '配置变更版本号（每次修改配置推进，供变更审计使用）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_stock_policy_tenant_wh_sku` (`tenant_id`, `warehouse_id`, `sku_id`),
    KEY `idx_wms_stock_policy_tenant_sku` (`tenant_id`, `sku_id`)
) COMMENT ='库存策略（仓库 + SKU 的安全库存配置；库存数量以 LPN 为唯一真源）';

CREATE TABLE `wms_lpn`
(
    `id`              bigint unsigned primary key auto_increment,
    `code`            varchar(64)     not null default '' comment 'LPN 号（仓库内唯一，创建后不可变，缺省由发号器生成，可由外部扫码传入）',
    `lpn_type`        varchar(16)     not null default 'PALLET' comment 'LPN 类型（容器形态）：PALLET 托盘 / CARTON 纸箱 / TOTE 周转箱 / BAG 袋 / EACH 单品',
    `warehouse_id`    bigint unsigned not null comment '仓库 wms_warehouse.id',
    `warehouse_name`  varchar(128)    not null default '' comment '仓库名称（写入时冗余快照）',
    `location_id`     bigint unsigned null default null comment '当前库位 wms_location.id；NULL 表示在途 / 未上架',
    `location_code`   varchar(64)     not null default '' comment '库位编码（写入时冗余快照）',
    `sku_id`          bigint unsigned not null comment 'MDM 物料 SKU md_sku.id（一个 LPN 只装一种 SKU）',
    `sku_code`        varchar(64)     not null default '' comment 'SKU 编码（写入时冗余快照）',
    `sku_name`        varchar(255)    not null default '' comment 'SKU 名称（写入时冗余快照）',
    `batch_no`        varchar(64)     null default null comment '批次号（一个 LPN 只装一个批次；批次管理物料必填，非批次物料为空）',
    `production_date` date            null default null comment '生产日期',
    `expiry_date`     date            null default null comment '有效期至（FEFO 拣货排序依据）',
    `unit_weight`     decimal(18, 3)  null default null comment '单件重量（kg），从 md_material.weight 快照（1 个基础计量单位净重）；仅单规格 SKU 适用，多规格重量需 MDM SKU 规格级字段（当前缺失），LPN 维度不可用',
    `unit_volume`     decimal(18, 3)  null default null comment '单件体积（cm³，与 md_material.volume 同单位），从物料快照；仅单规格 SKU 适用，多规格体积需 MDM SKU 规格级字段（当前缺失），LPN 维度不可用',
    `available_qty`   decimal(18, 3)  not null default 0.000 comment '可用数量',
    `locked_qty`      decimal(18, 3)  not null default 0.000 comment '锁定数量',
    `frozen_qty`      decimal(18, 3)  not null default 0.000 comment '冻结数量',
    `total_qty`       decimal(18, 3)  not null default 0.000 comment '总数量 = 可用 + 锁定 + 冻结',
    `remark`          varchar(512)    null default null comment '备注',
    `version`         int unsigned    not null default 0 comment '乐观锁版本号（库存变动走 CAS）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_lpn_tenant_wh_code` (`tenant_id`, `warehouse_id`, `code`),
    KEY `idx_wms_lpn_tenant_type` (`tenant_id`, `lpn_type`),
    KEY `idx_wms_lpn_tenant_wh_sku_expiry` (`tenant_id`, `warehouse_id`, `sku_id`, `expiry_date`),
    KEY `idx_wms_lpn_tenant_loc` (`tenant_id`, `location_id`),
    KEY `idx_wms_lpn_tenant_batch` (`tenant_id`, `batch_no`),
    KEY `idx_wms_lpn_tenant_expiry` (`tenant_id`, `expiry_date`),
    CONSTRAINT `ck_wms_lpn_qty` CHECK (`available_qty` >= 0 AND `locked_qty` >= 0 AND `frozen_qty` >= 0
        AND `total_qty` = `available_qty` + `locked_qty` + `frozen_qty`)
) COMMENT ='LPN 库存单元（库存数量唯一真源：仓库 / 库位 / SKU / 批次 / 效期）';

-- 库存冻结单：一张单对一个 LPN 的部分数量冻结，同一 LPN 可多笔叠加；
-- 状态由 released_qty / freeze_qty 推进：FREEZING 冻结中 / PARTIAL_RELEASED 部分解冻 / RELEASED 已解冻。
-- wms_lpn.frozen_qty = 该 LPN 未全部释放冻结单的 (freeze_qty - released_qty) 之和。
CREATE TABLE `wms_stock_freeze`
(
    `id`              bigint unsigned primary key auto_increment,
    `code`            varchar(64)     not null default '' comment '冻结单号（租户内唯一，创建后不可变，缺省由发号器生成）',
    `lpn_id`          bigint unsigned not null comment '被冻结的库存单元 wms_lpn.id',
    `lpn_code`        varchar(64)     not null default '' comment 'LPN 号（写入时冗余快照）',
    `warehouse_id`    bigint unsigned not null comment '仓库 wms_warehouse.id',
    `warehouse_name`  varchar(128)    not null default '' comment '仓库名称（写入时冗余快照）',
    `location_id`     bigint unsigned not null comment '冻结时所在库位 wms_location.id（必填，冻结一定发生在某库位；快照不随后续转移刷新）',
    `location_code`   varchar(64)     not null default '' comment '库位编码（写入时冗余快照）',
    `sku_id`          bigint unsigned not null comment 'MDM 物料 SKU md_sku.id',
    `sku_code`        varchar(64)     not null default '' comment 'SKU 编码（写入时冗余快照）',
    `sku_name`        varchar(255)    not null default '' comment 'SKU 名称（写入时冗余快照）',
    `batch_no`        varchar(64)     null default null comment '批次号（写入时冗余快照）',
    `expiry_date`     date            null default null comment '有效期至（写入时冗余快照）',
    `freeze_qty`      decimal(18, 3)  not null default 0.000 comment '本单冻结数量',
    `released_qty`    decimal(18, 3)  not null default 0.000 comment '已解冻数量（0 <= released_qty <= freeze_qty）',
    `status`          varchar(16)     not null default 'FREEZING' comment '状态：FREEZING 冻结中 / PARTIAL_RELEASED 部分解冻 / RELEASED 已解冻',
    `reason`          varchar(512)    not null default '' comment '冻结原因',
    `related_order_no` varchar(64)    not null default '' comment '关联业务单号（质检单 / 盘点单 / 工单等，不局限订单）',
    `release_time`    datetime(3)     null default null comment '全部解冻完成时间；部分解冻时为空',
    `remark`          varchar(512)    not null default '' comment '备注',
    `version`         int unsigned    not null default 0 comment '乐观锁版本号（部分解冻走 CAS）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_stock_freeze_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_stock_freeze_tenant_lpn_status` (`tenant_id`, `lpn_id`, `status`),
    KEY `idx_wms_stock_freeze_tenant_status` (`tenant_id`, `status`),
    KEY `idx_wms_stock_freeze_tenant_related` (`tenant_id`, `related_order_no`),
    CONSTRAINT `ck_wms_stock_freeze_qty` CHECK (`freeze_qty` > 0 AND `released_qty` >= 0 AND `released_qty` <= `freeze_qty`),
    CONSTRAINT `ck_wms_stock_freeze_status` CHECK (
        (`status` = 'FREEZING'         AND `released_qty` = 0)
     OR (`status` = 'PARTIAL_RELEASED' AND `released_qty` > 0 AND `released_qty` < `freeze_qty`)
     OR (`status` = 'RELEASED'         AND `released_qty` = `freeze_qty`)
    )
) COMMENT ='库存冻结单（LPN 内部分数量冻结，支持同一 LPN 多笔叠加）';

-- ===== 单据层：入库单 =====
CREATE TABLE `wms_inbound_order`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '入库单号（租户内唯一，创建后不可变）',
    `inbound_type` varchar(16) not null comment 'PURCHASE_IN / RETURN_SUPPLIER / RETURN_CUSTOMER（调拨移入由 transfer_order 驱动，不建入库单）',
    `status` varchar(16) not null default 'CREATED' comment 'CREATED / ARRIVED / RECEIVING / COMPLETED / CANCELLED',
    `warehouse_id` bigint unsigned not null comment '目标仓库 wms_warehouse.id',
    `warehouse_name` varchar(128) not null default '' comment '仓库名称快照',
    `source_order_type` varchar(16) not null default 'OTHER' comment '来源单据类型：PURCHASE_ORDER / RETURN_ORDER / TRANSFER_ORDER / OTHER',
    `source_order_no` varchar(64) not null default '' comment '来源单号（采购单 / 退货单等）',
    `partner_type` varchar(16) not null default 'SUPPLIER' comment '往来方类型：SUPPLIER / CUSTOMER / WAREHOUSE',
    `partner_id` bigint unsigned null default null comment '往来方 id（无跨库外键）',
    `partner_name` varchar(128) not null default '' comment '往来方名称快照',
    `plan_date` datetime(3) null default null comment '计划到货时间',
    `remark` varchar(512) not null default '',
    `version` int unsigned not null default 0 comment '乐观锁版本号',
    `tenant_id` bigint not null default 0 comment '租户',
    `feature` bigint unsigned not null default 0 comment '特性位（首期无登记位）',
    `ext` json null comment '只放非检索扩展字段，禁止筛选条件 / json 索引',
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_inbound_order_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_inbound_order_tenant_wh_status` (`tenant_id`, `warehouse_id`, `status`),
    KEY `idx_wms_inbound_order_tenant_source` (`tenant_id`, `source_order_no`)
) COMMENT ='入库单头表（薄单据：只记单据级信息）';

CREATE TABLE `wms_inbound_item`
(
    `id` bigint unsigned primary key auto_increment,
    `order_id` bigint unsigned not null comment '所属入库单 wms_inbound_order.id',
    `line_no` int unsigned not null comment '行号（单据内唯一）',
    `sku_id` bigint unsigned not null, `sku_code` varchar(64) not null default '', `sku_name` varchar(255) not null default '',
    `batch_no` varchar(64) null default null comment '计划批次（实际以 LPN 为准）',
    `expiry_date` date null default null comment '计划效期（实际以 LPN 为准）',
    `plan_qty` decimal(18, 3) not null default 0.000 comment '计划数量',
    `received_qty` decimal(18, 3) not null default 0.000 comment '累计实收（作业进度，非库存余额，禁止用于库存判断）',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_inbound_item_order_line` (`order_id`, `line_no`),
    KEY `idx_wms_inbound_item_sku` (`sku_id`)
) COMMENT ='入库单明细（只记计划 + 实收作业进度，非库存余额）';

-- ===== 单据层：出库单 =====
CREATE TABLE `wms_outbound_order`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '出库单号（租户内唯一）',
    `outbound_type` varchar(16) not null comment 'SALE / MATERIAL（调拨移出由 transfer_order 驱动，不建出库单）',
    `status` varchar(16) not null default 'CREATED' comment 'CREATED / ALLOCATED / PICKING / CHECKED / SHIPPED / COMPLETED / CANCELLED',
    `warehouse_id` bigint unsigned not null, `warehouse_name` varchar(128) not null default '',
    `source_order_no` varchar(64) not null default '' comment '来源单号',
    `receiver_type` varchar(16) not null default '' comment 'CUSTOMER / DEPARTMENT / WAREHOUSE',
    `receiver_id` bigint unsigned null default null, `receiver_name` varchar(128) not null default '',
    `wave_id` bigint unsigned null default null comment '关联波次 wms_wave.id（可空）',
    `consignee` varchar(64) not null default '' comment '收货人',
    `consignee_phone` varchar(128) not null default '' comment '收货人电话（加密存储，密文预留）',
    `delivery_address` varchar(512) not null default '' comment '收货地址',
    `plan_date` datetime(3) null default null comment '计划发货时间',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `tenant_id` bigint not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_outbound_order_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_outbound_order_tenant_wh_status` (`tenant_id`, `warehouse_id`, `status`),
    KEY `idx_wms_outbound_order_tenant_wave` (`tenant_id`, `wave_id`),
    KEY `idx_wms_outbound_order_tenant_source` (`tenant_id`, `source_order_no`)
) COMMENT ='出库单头表（薄单据：只记单据级信息与发货信息）';

CREATE TABLE `wms_outbound_item`
(
    `id` bigint unsigned primary key auto_increment,
    `order_id` bigint unsigned not null, `line_no` int unsigned not null,
    `sku_id` bigint unsigned not null, `sku_code` varchar(64) not null default '', `sku_name` varchar(255) not null default '',
    `batch_no` varchar(64) null default null comment '指定批次（FEFO 时为空）',
    `expiry_date` date null default null,
    `plan_qty` decimal(18, 3) not null default 0.000,
    `picked_qty` decimal(18, 3) not null default 0.000 comment '累计拣出（作业进度，非库存余额）',
    `checked_qty` decimal(18, 3) not null default 0.000 comment '累计复核通过（作业进度，非库存余额）',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_outbound_item_order_line` (`order_id`, `line_no`),
    KEY `idx_wms_outbound_item_sku` (`sku_id`)
) COMMENT ='出库单明细（只记计划 + 拣货复核进度，非库存余额）';

-- ===== 单据层：调拨单（仅跨仓货权转移） =====
CREATE TABLE `wms_transfer_order`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '调拨单号（租户内唯一）',
    `transfer_type` varchar(16) not null default 'INTER_WAREHOUSE' comment 'INTER_WAREHOUSE / INTER_COMPANY',
    `status` varchar(16) not null default 'CREATED' comment 'CREATED / SHIPPED / IN_TRANSIT / RECEIVED / COMPLETED / CANCELLED',
    `from_warehouse_id` bigint unsigned not null, `from_warehouse_name` varchar(128) not null default '',
    `to_warehouse_id` bigint unsigned not null, `to_warehouse_name` varchar(128) not null default '',
    `source_order_no` varchar(64) not null default '',
    `plan_date` datetime(3) null default null comment '计划发运时间',
    `ship_time` datetime(3) null default null comment '调出确认时间',
    `receive_time` datetime(3) null default null comment '调入确认时间',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `tenant_id` bigint not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_transfer_order_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_transfer_order_tenant_from` (`tenant_id`, `from_warehouse_id`, `status`),
    KEY `idx_wms_transfer_order_tenant_to` (`tenant_id`, `to_warehouse_id`, `status`)
) COMMENT ='调拨单头表（跨仓货权转移，含在途与双方确认；同仓移位不建单）';

CREATE TABLE `wms_transfer_item`
(
    `id` bigint unsigned primary key auto_increment,
    `order_id` bigint unsigned not null, `line_no` int unsigned not null,
    `sku_id` bigint unsigned not null, `sku_code` varchar(64) not null default '', `sku_name` varchar(255) not null default '',
    `batch_no` varchar(64) null default null, `expiry_date` date null default null,
    `plan_qty` decimal(18, 3) not null default 0.000,
    `shipped_qty` decimal(18, 3) not null default 0.000 comment '累计实发（作业进度，非库存余额）',
    `received_qty` decimal(18, 3) not null default 0.000 comment '累计实收（作业进度，非库存余额）',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_transfer_item_order_line` (`order_id`, `line_no`),
    KEY `idx_wms_transfer_item_sku` (`sku_id`)
) COMMENT ='调拨明细（只记计划 + 发运收货进度，非库存余额）';

-- ===== 作业层：波次 =====
CREATE TABLE `wms_wave`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '波次号（租户内唯一）',
    `warehouse_id` bigint unsigned not null, `warehouse_name` varchar(128) not null default '',
    `wave_type` varchar(16) not null default '' comment '波次类型（web-options）',
    `status` varchar(16) not null default 'CREATED' comment 'CREATED / RELEASED / PICKING / COMPLETED / CANCELLED',
    `rule` json null comment '创建规则快照（非检索字段，不建 json 索引）',
    `release_time` datetime(3) null default null,
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `tenant_id` bigint not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_wave_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_wave_tenant_wh_status` (`tenant_id`, `warehouse_id`, `status`)
) COMMENT ='波次单（出库拣货分组调度，不持有库存）';

CREATE TABLE `wms_wave_item`
(
    `id` bigint unsigned primary key auto_increment,
    `wave_id` bigint unsigned not null,
    `outbound_order_id` bigint unsigned not null comment '纳入波次的出库单 wms_outbound_order.id',
    `outbound_item_id` bigint unsigned not null comment '纳入波次的出库明细 wms_outbound_item.id',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_wave_item_wave_outbound` (`wave_id`, `outbound_item_id`),
    KEY `idx_wms_wave_item_wave` (`wave_id`)
) COMMENT ='波次明细（波次与出库行的调度关联，不持有库存）';

-- ===== 作业层：拣货 / 复核 / 质检任务 =====
CREATE TABLE `wms_pick_task`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '任务号（租户内唯一）',
    `wave_id` bigint unsigned null default null comment '来源波次（直拣可空）',
    `outbound_order_id` bigint unsigned not null, `outbound_item_id` bigint unsigned not null,
    `warehouse_id` bigint unsigned not null, `warehouse_name` varchar(128) not null default '',
    `location_id` bigint unsigned not null, `location_code` varchar(64) not null default '',
    `lpn_id` bigint unsigned not null, `lpn_code` varchar(64) not null default '',
    `sku_id` bigint unsigned not null, `sku_code` varchar(64) not null default '', `sku_name` varchar(255) not null default '',
    `pick_qty` decimal(18, 3) not null default 0.000 comment '应拣数量',
    `picked_qty` decimal(18, 3) not null default 0.000 comment '已拣（作业进度，非库存余额）',
    `status` varchar(16) not null default 'PENDING' comment 'PENDING / PICKING / PICKED / CANCELLED',
    `operator_id` bigint unsigned null default null, `operator` varchar(64) not null default '',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `tenant_id` bigint not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_pick_task_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_pick_task_tenant_wave` (`tenant_id`, `wave_id`),
    KEY `idx_wms_pick_task_tenant_order` (`tenant_id`, `outbound_order_id`),
    KEY `idx_wms_pick_task_tenant_lpn` (`tenant_id`, `lpn_id`),
    KEY `idx_wms_pick_task_tenant_status` (`tenant_id`, `status`)
) COMMENT ='拣货任务（库位 + LPN + SKU 的作业单元，不持有库存余额）';

CREATE TABLE `wms_check_task`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '任务号（租户内唯一）',
    `source_type` varchar(16) not null default 'PICK_TASK' comment 'PICK_TASK / DIRECT',
    `source_id` bigint unsigned not null comment '来源对象 id（拣货任务或出库单）',
    `outbound_order_id` bigint unsigned not null,
    `warehouse_id` bigint unsigned not null, `warehouse_name` varchar(128) not null default '',
    `lpn_id` bigint unsigned not null, `lpn_code` varchar(64) not null default '',
    `sku_id` bigint unsigned not null, `sku_code` varchar(64) not null default '', `sku_name` varchar(255) not null default '',
    `check_qty` decimal(18, 3) not null default 0.000,
    `checked_qty` decimal(18, 3) not null default 0.000 comment '已复核（作业进度，非库存余额）',
    `status` varchar(16) not null default 'PENDING' comment 'PENDING / CHECKING / PASSED / FAILED / CANCELLED',
    `operator_id` bigint unsigned null default null, `operator` varchar(64) not null default '',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `tenant_id` bigint not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_check_task_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_check_task_tenant_source` (`tenant_id`, `source_type`, `source_id`),
    KEY `idx_wms_check_task_tenant_status` (`tenant_id`, `status`)
) COMMENT ='复核任务（发货前复核，不持有库存余额）';

CREATE TABLE `wms_quality_task`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '任务号（租户内唯一）',
    `source_type` varchar(16) not null comment 'INBOUND / IN_STOCK / RETURN',
    `source_id` bigint unsigned null default null comment '来源对象 id（入库单 / LPN 等）',
    `source_no` varchar(64) not null default '' comment '来源单号快照',
    `warehouse_id` bigint unsigned not null, `warehouse_name` varchar(128) not null default '',
    `lpn_id` bigint unsigned null default null comment '在库抽检时必填，入库质检可空',
    `lpn_code` varchar(64) not null default '',
    `sku_id` bigint unsigned not null, `sku_code` varchar(64) not null default '', `sku_name` varchar(255) not null default '',
    `check_qty` decimal(18, 3) not null default 0.000,
    `status` varchar(16) not null default 'PENDING' comment '流程状态：PENDING 待初检 / HOLD 不合格待处置 / DISPOSING 处置中 / CLOSED 已结案',
    `result` varchar(16) not null default 'PENDING' comment '最新一轮检验结论快照：PENDING / PASS / FAIL / PARTIAL；真值在 wms_quality_inspection.result',
    `close_type` varchar(16) null default null comment '结案方式：PASS / CONCESSION / SORT / RETURN / SCRAP / REWORK_DONE，status=CLOSED 时必填',
    `round` int unsigned not null default 0 comment '当前检验轮次：0 未检，1 初检，2+ 复检 / 挑选 / 返工后复检',
    `freeze_id` bigint unsigned null default null comment '当前生效冻结单 wms_stock_freeze.id（不合格时生成；是否仍有冻结量以冻结单为准）',
    `inspector_id` bigint unsigned null default null, `inspector` varchar(64) not null default '',
    `inspect_time` datetime(3) null default null,
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `tenant_id` bigint not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_quality_task_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_quality_task_tenant_source` (`tenant_id`, `source_type`, `source_id`),
    KEY `idx_wms_quality_task_tenant_lpn` (`tenant_id`, `lpn_id`),
    KEY `idx_wms_quality_task_tenant_freeze` (`tenant_id`, `freeze_id`),
    KEY `idx_wms_quality_task_tenant_status` (`tenant_id`, `status`)
) COMMENT ='质检任务（流程状态与最新结论快照；结论真值在检验记录，冻结真值在 wms_stock_freeze）';

-- 检验记录（append-only）：每轮检验一条，结论错了只新增轮次不回改；轮次 + predecessor_id 构成检验链。
-- 数量字段是抽检作业记录（送检/抽检/合格/不合格量），不是库存余额；库存变动看 stock_record。
-- 无 tenant_id（从属于已隔离父任务），以本表为入口的查询必须先经父任务确认归属。
CREATE TABLE `wms_quality_inspection`
(
    `id` bigint unsigned primary key auto_increment,
    `task_id` bigint unsigned not null comment '所属质检任务 wms_quality_task.id',
    `round` int unsigned not null comment '检验轮次：1 初检，2+ 复检 / 挑选 / 返工后复检（任务内递增）',
    `type` varchar(16) not null comment '检验类型：INITIAL / RECHECK / ARBITRATION / SORT / REWORK',
    `disposition_id` bigint unsigned null default null comment '触发本轮检验的处置记录 wms_quality_disposition.id（初检为 null）',
    `predecessor_id` bigint unsigned null default null comment '上一轮检验记录 id，构成检验链（初检为 null）',
    `result` varchar(16) not null comment '检验结论：PASS / FAIL / PARTIAL',
    `check_qty` decimal(18, 3) not null default 0.000 comment '送检数量（作业记录，非库存余额）',
    `sample_qty` decimal(18, 3) not null default 0.000 comment '抽检数量（全检时等于 check_qty）',
    `pass_qty` decimal(18, 3) not null default 0.000 comment '合格数量',
    `fail_qty` decimal(18, 3) not null default 0.000 comment '不合格数量',
    `freeze_id` bigint unsigned null default null comment '本轮结束后关联/生效的冻结单，仅追溯，真值在 wms_stock_freeze',
    `basis` varchar(255) not null default '' comment '检验依据 / 标准（写入时快照）',
    `defect_desc` varchar(512) not null default '' comment '不良描述',
    `inspector_id` bigint unsigned null default null, `inspector` varchar(64) not null default '',
    `inspect_time` datetime(3) null default null,
    `remark` varchar(512) not null default '',
    -- append-only：无 tenant_id、无 modifier* 列，靠父任务间接隔离，查询接口必须经主表校验归属
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    UNIQUE KEY `uk_wms_quality_inspection_task_round` (`task_id`, `round`),
    KEY `idx_wms_quality_inspection_task_type` (`task_id`, `type`),
    KEY `idx_wms_quality_inspection_predecessor` (`predecessor_id`),
    KEY `idx_wms_quality_inspection_disposition` (`disposition_id`)
) COMMENT ='质检检验记录（append-only；每轮一条，任务 result 真值所在）';

-- 不合格处置记录：每个处置动作一条，承载申请 / 审批回写 / 执行结果；审批引擎在外部，WMS 只落结果。
-- 无 tenant_id（从属于已隔离父任务），以本表为入口的查询必须先经父任务确认归属。
CREATE TABLE `wms_quality_disposition`
(
    `id` bigint unsigned primary key auto_increment,
    `task_id` bigint unsigned not null comment '所属质检任务 wms_quality_task.id',
    `inspection_id` bigint unsigned not null comment '触发本次处置的检验记录 wms_quality_inspection.id',
    `type` varchar(16) not null comment '处置类型：RECHECK / CONCESSION / SORT / RETURN / SCRAP / REWORK',
    `status` varchar(16) not null default 'PENDING' comment '处置状态：PENDING / APPROVED / REJECTED / EXECUTED / CANCELLED',
    `qty` decimal(18, 3) not null default 0.000 comment '处置数量（支持部分处置；作业记录，非库存余额）',
    `reason` varchar(512) not null default '' comment '处置原因 / 申请说明',
    `related_order_no` varchar(64) not null default '' comment '关联退货 / 报废等上层单据号（写入时快照）',
    `result_inspection_id` bigint unsigned null default null comment '处置执行后产生的新检验记录 id（复检 / 挑选 / 返工后复检）',
    `applicant_id` bigint unsigned null default null, `applicant` varchar(64) not null default '',
    `apply_time` datetime(3) null default null,
    `approval_result` varchar(16) null default null comment '审批结果：APPROVE 通过 / REJECT 驳回（上层审批回写）',
    `approver_id` bigint unsigned null default null, `approver` varchar(64) not null default '',
    `approve_time` datetime(3) null default null, `approve_remark` varchar(512) not null default '',
    `executor_id` bigint unsigned null default null, `executor` varchar(64) not null default '',
    `execute_time` datetime(3) null default null,
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    -- 无 tenant_id（从属于已隔离父任务），靠父任务间接隔离，查询接口必须经主表校验归属
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_wms_quality_disposition_task` (`task_id`, `status`),
    KEY `idx_wms_quality_disposition_inspection` (`inspection_id`),
    KEY `idx_wms_quality_disposition_result_inspection` (`result_inspection_id`)
) COMMENT ='质检不合格处置记录（复检/让步/挑选/退货/报废/返工；审批由上层驱动）';

-- ===== 作业层：盘点单 =====
CREATE TABLE `wms_stock_check`
(
    `id` bigint unsigned primary key auto_increment,
    `code` varchar(64) not null default '' comment '盘点单号（租户内唯一）',
    `check_type` varchar(16) not null default 'DYNAMIC' comment 'DYNAMIC 动态 / STATIC 静态',
    `scope_type` varchar(16) not null default 'WAREHOUSE' comment 'WAREHOUSE / ZONE / LOCATION',
    `scope_id` bigint unsigned null default null comment '盘点范围 id（可空表示全仓）',
    `warehouse_id` bigint unsigned not null, `warehouse_name` varchar(128) not null default '',
    `status` varchar(16) not null default 'CREATED' comment 'CREATED / COUNTING / RECOUNTING / CONFIRMED / COMPLETED / CANCELLED',
    `recheck_flag` tinyint not null default 0 comment '是否进入复盘：0 否 / 1 是',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `tenant_id` bigint not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_stock_check_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_stock_check_tenant_wh_status` (`tenant_id`, `warehouse_id`, `status`)
) COMMENT ='盘点单（差异确认后走 ADJUST 流水，不维护库存余额；账面实时查 LPN）';

CREATE TABLE `wms_stock_check_item`
(
    `id` bigint unsigned primary key auto_increment,
    `check_id` bigint unsigned not null, `line_no` int unsigned not null,
    `location_id` bigint unsigned null default null, `location_code` varchar(64) not null default '',
    `lpn_id` bigint unsigned null default null, `lpn_code` varchar(64) not null default '',
    `sku_id` bigint unsigned not null, `sku_code` varchar(64) not null default '', `sku_name` varchar(255) not null default '',
    `actual_qty` decimal(18, 3) not null default 0.000 comment '实盘数量（作业结果，非库存余额）',
    `recheck_qty` decimal(18, 3) not null default 0.000 comment '复盘数量（作业结果，非库存余额）',
    `remark` varchar(512) not null default '', `version` int unsigned not null default 0,
    `feature` bigint unsigned not null default 0, `ext` json null,
    `creator_id` bigint not null, `creator` varchar(64) not null,
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null, `modifier` varchar(64) null,
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_stock_check_item_check_line` (`check_id`, `line_no`),
    KEY `idx_wms_stock_check_item_lpn` (`lpn_id`),
    KEY `idx_wms_stock_check_item_sku` (`sku_id`)
) COMMENT ='盘点明细（不存账面余额快照，差异走 ADJUST 流水）';

-- 出入库流水（append-only）：每次库存变动一条，变动前后数量写入 quantity_snapshot JSON（不查询）；
-- biz_type 存枚举名（PURCHASE_IN / RETURN_IN / PUTAWAY / ORDER_RESERVE / ORDER_RELEASE /
-- FREEZE / UNFREEZE / ORDER_SHIP / TRANSFER_OUT / TRANSFER_IN / ADJUST / LOCATION_MOVE）；
-- direction 存 IN 实物入 / OUT 实物出 / NONE 状态或位置变更（不影响仓库级总量）。
-- FREEZE / UNFREEZE 为 available ↔ frozen 转换，freeze_id / freeze_no 关联冻结单，reason 记录业务原因。
-- ORDER_RESERVE / ORDER_RELEASE 为 available ↔ locked 转换：出库单 ALLOCATED 时预占，拣货失败 / 取消时释放；
-- 必须带 source_type=OUTBOUND + source_id + source_item_id + related_order_no，按出库单聚合得净锁定量。
CREATE TABLE `wms_stock_record`
(
    `id`                  bigint unsigned primary key auto_increment,
    `code`                varchar(64)     not null default '' comment '流水单号（租户内唯一）',
    `warehouse_id`        bigint unsigned not null comment '仓库 wms_warehouse.id',
    `warehouse_name`      varchar(128)    not null default '' comment '仓库名称（写入时冗余快照）',
    `location_id`         bigint unsigned null default null comment '发生库位 wms_location.id（转移时为源库位）；在途 / 未上架 LPN 为空，与 wms_lpn.location_id 一致',
    `location_code`       varchar(64)     not null default '' comment '发生库位编码（写入时冗余快照，无库位时为空串）',
    `target_location_id`  bigint unsigned null default null comment '目标库位 wms_location.id：LOCATION_MOVE 转移目标、PUTAWAY 上架目标；其它业务为空',
    `target_location_code` varchar(64)    not null default '' comment '转移目标库位编码（写入时冗余快照）',
    `lpn_id`              bigint unsigned not null comment '发生变动的库存单元 wms_lpn.id',
    `lpn_code`            varchar(64)     not null default '' comment 'LPN 号（写入时冗余快照）',
    `batch_no`            varchar(64)     null default null comment '批次号（写入时冗余快照）',
    `production_date`     date            null default null comment '生产日期（写入时冗余快照）',
    `expiry_date`         date            null default null comment '有效期至（写入时冗余快照）',
    `sku_id`              bigint unsigned not null comment 'MDM 物料 SKU md_sku.id',
    `sku_code`            varchar(64)     not null default '' comment 'SKU 编码（写入时冗余快照）',
    `sku_name`            varchar(255)    not null default '' comment 'SKU 名称（写入时冗余快照）',
    `biz_type`            varchar(32)     not null default '' comment '业务类型（枚举名）',
    `direction`           varchar(8)      not null default '' comment '方向：IN 实物入 / OUT 实物出 / NONE 状态或位置变更',
    `change_qty`          decimal(18, 3)  not null default 0.000 comment '变动数量（正数，方向见 direction）',
    `quantity_snapshot`   json            null comment '变动前后数量快照（仅审计记录，不查询/不建 json 索引）：wh.* 仓库级聚合仅审计报表禁止业务判断；lpn.* 为 LPN 三态与总量真值',
    `source_type`         varchar(32)     not null default '' comment '来源对象类型：INBOUND / OUTBOUND / TRANSFER / PICK_TASK / CHECK_TASK / QUALITY_TASK / STOCK_CHECK / SYSTEM',
    `source_id`           bigint unsigned null default null comment '来源对象 id（对应 source_type 的单据 / 任务 id）',
    `source_item_id`      bigint unsigned null default null comment '来源单据明细行 id（inbound_item / outbound_item / transfer_item / stock_check_item）',
    `related_order_no`    varchar(64)     not null default '' comment '关联业务单号（采购单 / 订单号 / 质检单 / 工单等，不局限订单）',
    `freeze_id`           bigint unsigned null default null comment '冻结单 wms_stock_freeze.id（FREEZE / UNFREEZE 必填，解冻指向原冻结单）',
    `freeze_no`           varchar(64)     not null default '' comment '冻结单号（写入时冗余快照，FREEZE / UNFREEZE 必填）',
    `reason`              varchar(512)    not null default '' comment '业务原因（冻结/解冻原因，其它业务可空）',
    `remark`              varchar(512)    not null default '' comment '备注',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    UNIQUE KEY `uk_wms_stock_record_tenant_code` (`tenant_id`, `code`),
    KEY `idx_wms_stock_record_tenant_wh_sku` (`tenant_id`, `warehouse_id`, `sku_id`),
    KEY `idx_wms_stock_record_tenant_lpn` (`tenant_id`, `lpn_id`),
    KEY `idx_wms_stock_record_tenant_loc` (`tenant_id`, `location_id`),
    KEY `idx_wms_stock_record_tenant_batch` (`tenant_id`, `batch_no`),
    KEY `idx_wms_stock_record_tenant_biz_type` (`tenant_id`, `biz_type`),
    KEY `idx_wms_stock_record_tenant_source` (`tenant_id`, `source_type`, `source_id`),
    KEY `idx_wms_stock_record_tenant_source_item` (`tenant_id`, `source_item_id`),
    KEY `idx_wms_stock_record_tenant_related` (`tenant_id`, `related_order_no`),
    KEY `idx_wms_stock_record_tenant_freeze` (`tenant_id`, `freeze_id`),
    KEY `idx_wms_stock_record_tenant_freeze_no` (`tenant_id`, `freeze_no`),
    KEY `idx_wms_stock_record_tenant_time` (`tenant_id`, `create_time`)
) COMMENT ='出入库流水（append-only，记录每次库存变动，驱动 LPN 与冻结单变化）';

-- 通用变更日志（append-only）：记录主数据 / 单据 / 任务的字段级变更；库存数量变动由 wms_stock_record 承载，不重复记此表。
-- 明细行变更归到父单据的 ref_type + ref_id；敏感字段（warehouse.contact_phone / outbound_order.consignee_phone）
-- 写入前必须按 MaskType.MOBILE 掩码；无 tenant_id，靠 ref_type + ref_id 间接隔离，查询接口必须先经主表校验归属。
CREATE TABLE `wms_log`
(
    `id`             bigint unsigned primary key auto_increment,
    `ref_type`       varchar(32)    not null comment '归属对象类型（枚举名）：WAREHOUSE / ZONE / LOCATION / LPN / STOCK_POLICY / STOCK_FREEZE / INBOUND_ORDER / OUTBOUND_ORDER / TRANSFER_ORDER / WAVE / PICK_TASK / CHECK_TASK / QUALITY_TASK / STOCK_CHECK，由 web-options 下发',
    `ref_id`         bigint unsigned not null comment '归属对象 id（对应 ref_type 的主表 id；明细行变更记父单据 id）',
    `action`         varchar(16)    not null comment '变更动作：CREATE / UPDATE（状态推进含取消均记 UPDATE，摘要中写明）',
    `summary`        varchar(2048)  not null default '' comment '变更摘要（人类可读，敏感字段已掩码）',
    `old_value`      json           null comment '变更前快照（敏感字段已掩码，创建时为空）',
    `new_value`      json           null comment '变更后快照（敏感字段已掩码）',

    -- append-only 日志表：无 tenant_id、无 modifier* 列，靠 ref_type + ref_id 间接隔离，查询接口必须经主表校验归属
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '操作者id',
    `creator`     varchar(64)    not null comment '操作者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    KEY `idx_wms_log_ref` (`ref_type`, `ref_id`, `id`)
) COMMENT ='WMS 通用变更日志（append-only，靠 ref_type + ref_id 隔离；库存数量变动不记此表）';
