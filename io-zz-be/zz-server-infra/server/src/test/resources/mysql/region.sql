-- 行政区划表（全局公共基础数据：国家/省/市/县/乡镇）
-- 说明：region 为跨租户共享的静态基础数据，实体不含租户/审计列，表结构与 Region.java 一一对应；
--       主键为 IdType.INPUT（行政区划通常以编码作为 id 由导入脚本写入），因此不设置 auto_increment。
CREATE TABLE `region`
(
    `id`        bigint unsigned primary key COMMENT '主键ID（行政区划代码，由外部导入/调用方按 INPUT 传入）',
    `code`      VARCHAR(64)    NOT NULL DEFAULT '' COMMENT '编码',
    `name`      VARCHAR(128)   NOT NULL DEFAULT '' COMMENT '名称',
    `parent_id` bigint unsigned NOT NULL DEFAULT 0 COMMENT '父级ID（0 表示根节点/国家级）',
    `level`     SMALLINT       NOT NULL DEFAULT 0 COMMENT '层级，国家从0开始：0国家 / 1省 / 2市 / 3县 / 4乡镇',
    `lng`       DECIMAL(10, 7) NULL COMMENT '经度（东经正、西经负，范围[-180,180]）',
    `lat`       DECIMAL(10, 7) NULL COMMENT '纬度（北纬正、南纬负，范围[-90,90]）',
    `geo_hash`  VARCHAR(16)    NOT NULL DEFAULT '' COMMENT 'geohash 编码（新增/更新时由 lng/lat 自动计算）',
    `status`    VARCHAR(16)    NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',
    KEY `idx_region_parent_id` (`parent_id`),
    KEY `idx_region_code` (`code`),
    KEY `idx_region_name` (`name`)
) COMMENT ='行政区划（全局公共基础数据）';
