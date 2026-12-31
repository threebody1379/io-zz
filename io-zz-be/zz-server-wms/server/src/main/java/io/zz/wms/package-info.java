/**
 * 仓储管理（WMS）业务域：仓库 / 库区 / 库位主数据，LPN 库存单元、库存策略与冻结单，
 * 单据层（入库单 / 出库单 / 调拨单）与作业层（波次 / 拣货 / 复核 / 质检 / 盘点任务），以及出入库流水与通用变更日志。
 * 薄单据：头表记单据级信息，明细记计划与作业进度，库存真源始终在 LPN 与流水。
 * 领域模型按业务分包：io.zz.wms.core.domain（仓储主数据 + 库存核心 + 通用变更日志）、
 * io.zz.wms.inbound.domain（入库）、io.zz.wms.outbound.domain（出库与拣货复核）、
 * io.zz.wms.transfer.domain（调拨）、io.zz.wms.quality.domain（质检）、
 * io.zz.wms.stocktake.domain（盘点）；实体内枚举统一由 /web-options 下发，前端只做展示映射，不作为唯一真源。
 */
package io.zz.wms;
