/**
 * wms-server 库存域枚举与兜底字典
 * @description 页面优先使用后端 /web-options 下发的字典；请求失败时用本文件的内置字典兜底，
 * 常量与后端 io.zz.wms.core.domain 下各枚举保持一致。
 */
import type { WebOption } from '../common';

/** LPN 容器类型 */
export type WmsCoreLpnType = 'BAG' | 'CARTON' | 'EACH' | 'PALLET' | 'TOTE';

/** 库存流水业务类型 */
export type WmsCoreStockBizType =
  | 'ADJUST'
  | 'FREEZE'
  | 'LOCATION_MOVE'
  | 'ORDER_RELEASE'
  | 'ORDER_RESERVE'
  | 'ORDER_SHIP'
  | 'PURCHASE_IN'
  | 'PUTAWAY'
  | 'RETURN_IN'
  | 'TRANSFER_IN'
  | 'TRANSFER_OUT'
  | 'UNFREEZE';

/** 库存变动方向：IN 实物入 / OUT 实物出 / NONE 状态或位置变更 */
export type WmsCoreStockDirection = 'IN' | 'NONE' | 'OUT';

/** 来源单据类型 */
export type WmsCoreSourceType =
  | 'CHECK_TASK'
  | 'INBOUND'
  | 'OUTBOUND'
  | 'PICK_TASK'
  | 'QUALITY_TASK'
  | 'STOCK_CHECK'
  | 'SYSTEM'
  | 'TRANSFER';

/** 冻结单状态 */
export type WmsCoreFreezeStatus = 'FREEZING' | 'PARTIAL_RELEASED' | 'RELEASED';

/** 仓库类型 */
export type WmsCoreWarehouseType = 'SELF' | 'STORE' | 'THIRD_PARTY';

/** 库位类型 */
export type WmsCoreLocationType = 'DEFECTIVE' | 'NORMAL' | 'RETURN' | 'STAGING';

/** 入库类型 */
export type WmsInboundType = 'PURCHASE' | 'RETURN_CUSTOMER' | 'RETURN_SUPPLIER';

/** 入库单状态（由服务层按收货 / 上架进度推进） */
export type WmsInboundStatus =
  | 'ARRIVED'
  | 'CANCELLED'
  | 'COMPLETED'
  | 'CREATED'
  | 'RECEIVING';

/** 入库单来源单据类型 */
export type WmsInboundSourceOrderType =
  | 'OTHER'
  | 'PURCHASE_ORDER'
  | 'RETURN_ORDER'
  | 'TRANSFER_ORDER';

/** 入库单往来方类型 */
export type WmsInboundPartnerType = 'CUSTOMER' | 'SUPPLIER' | 'WAREHOUSE';

/** 出库类型 */
export type WmsOutboundType = 'MATERIAL' | 'SALE';

/** 出库单状态（由服务层按分配 / 拣货 / 复核 / 发货进度推进） */
export type WmsOutboundStatus =
  | 'ALLOCATED'
  | 'CANCELLED'
  | 'CHECKED'
  | 'COMPLETED'
  | 'CREATED'
  | 'PICKING'
  | 'SHIPPED';

/** 出库单收货方类型 */
export type WmsOutboundReceiverType = 'CUSTOMER' | 'DEPARTMENT' | 'WAREHOUSE';

/** 拣货任务状态 */
export type WmsOutboundPickStatus =
  | 'CANCELLED'
  | 'PENDING'
  | 'PICKED'
  | 'PICKING';

/** 复核任务状态 */
export type WmsOutboundCheckStatus =
  | 'CANCELLED'
  | 'CHECKING'
  | 'FAILED'
  | 'PASSED'
  | 'PENDING';

/** 质检任务来源（与 QualityTask.SourceType 一致，存枚举名） */
export type WmsQualitySourceType = 'IN_STOCK' | 'INBOUND' | 'RETURN';

/** 质检任务最新结论快照（与 QualityTask.QualityResult 一致） */
export type WmsQualityResult = 'FAIL' | 'PARTIAL' | 'PASS' | 'PENDING';

/** 质检任务流程状态（与 QualityTask.TaskStatus 一致） */
export type WmsQualityTaskStatus = 'CLOSED' | 'DISPOSING' | 'HOLD' | 'PENDING';

/** 质检结案方式（与 QualityTask.CloseType 一致） */
export type WmsQualityCloseType =
  | 'CONCESSION'
  | 'PASS'
  | 'RETURN'
  | 'REWORK_DONE'
  | 'SCRAP'
  | 'SORT';

/** 检验记录结论（与 QualityInspection.Result 一致） */
export type WmsQualityInspectionResult = 'FAIL' | 'PARTIAL' | 'PASS';

/** 检验类型（与 QualityInspection.InspectionType 一致） */
export type WmsQualityInspectionType =
  | 'ARBITRATION'
  | 'INITIAL'
  | 'RECHECK'
  | 'REWORK'
  | 'SORT';

/** 处置类型（与 QualityDisposition.DispositionType 一致） */
export type WmsQualityDispositionType =
  | 'CONCESSION'
  | 'RECHECK'
  | 'RETURN'
  | 'REWORK'
  | 'SCRAP'
  | 'SORT';

/** 处置状态（与 QualityDisposition.DispositionStatus 一致） */
export type WmsQualityDispositionStatus =
  | 'APPROVED'
  | 'CANCELLED'
  | 'EXECUTED'
  | 'PENDING'
  | 'REJECTED';

/** 审批结果（与 QualityDisposition.ApprovalResult 一致） */
export type WmsQualityApprovalResult = 'APPROVE' | 'REJECT';

/** 盘点类型（与 StockCheck.CheckType 一致） */
export type WmsStockCheckType = 'DYNAMIC' | 'STATIC';

/** 盘点范围类型（与 StockCheck.ScopeType 一致） */
export type WmsStockCheckScopeType = 'LOCATION' | 'WAREHOUSE' | 'ZONE';

/** 盘点单状态（与 StockCheck.StockCheckStatus 一致，由服务层推进） */
export type WmsStockCheckStatus =
  | 'CANCELLED'
  | 'COMPLETED'
  | 'CONFIRMED'
  | 'COUNTING'
  | 'CREATED'
  | 'RECOUNTING';

/** 调拨类型（与 TransferOrder.TransferType 一致） */
export type WmsTransferType = 'INTER_COMPANY' | 'INTER_WAREHOUSE';

/** 调拨单状态（与 TransferOrder.TransferStatus 一致，由服务层推进） */
export type WmsTransferStatus =
  | 'CANCELLED'
  | 'COMPLETED'
  | 'CREATED'
  | 'IN_TRANSIT'
  | 'RECEIVED'
  | 'SHIPPED';

export const WMS_CORE_LPN_TYPE_OPTIONS: WebOption[] = [
  { code: 'PALLET', name: '托盘' },
  { code: 'CARTON', name: '纸箱' },
  { code: 'TOTE', name: '周转箱' },
  { code: 'BAG', name: '袋' },
  { code: 'EACH', name: '单品' },
];

export const WMS_CORE_STOCK_BIZ_TYPE_OPTIONS: WebOption[] = [
  { code: 'PURCHASE_IN', name: '采购入库' },
  { code: 'RETURN_IN', name: '退货入库' },
  { code: 'PUTAWAY', name: '上架' },
  { code: 'ORDER_RESERVE', name: '订单占用' },
  { code: 'ORDER_RELEASE', name: '订单释放' },
  { code: 'FREEZE', name: '库存冻结' },
  { code: 'UNFREEZE', name: '库存解冻' },
  { code: 'ORDER_SHIP', name: '销售出库' },
  { code: 'ADJUST', name: '盘点调整' },
  { code: 'LOCATION_MOVE', name: '库位转移' },
  { code: 'TRANSFER_OUT', name: '调拨出库' },
  { code: 'TRANSFER_IN', name: '调拨入库' },
];

export const WMS_CORE_STOCK_DIRECTION_OPTIONS: WebOption[] = [
  { code: 'IN', name: '实物入库' },
  { code: 'OUT', name: '实物出库' },
  { code: 'NONE', name: '状态或位置变更' },
];

export const WMS_CORE_SOURCE_TYPE_OPTIONS: WebOption[] = [
  { code: 'INBOUND', name: '入库单' },
  { code: 'OUTBOUND', name: '出库单' },
  { code: 'TRANSFER', name: '调拨单' },
  { code: 'PICK_TASK', name: '拣货任务' },
  { code: 'CHECK_TASK', name: '复核任务' },
  { code: 'QUALITY_TASK', name: '质检任务' },
  { code: 'STOCK_CHECK', name: '盘点单' },
  { code: 'SYSTEM', name: '系统自动' },
];

export const WMS_CORE_FREEZE_STATUS_OPTIONS: WebOption[] = [
  { code: 'FREEZING', name: '冻结中' },
  { code: 'PARTIAL_RELEASED', name: '部分解冻' },
  { code: 'RELEASED', name: '已解冻' },
];

export const WMS_CORE_WAREHOUSE_TYPE_OPTIONS: WebOption[] = [
  { code: 'SELF', name: '自有仓' },
  { code: 'THIRD_PARTY', name: '第三方仓' },
  { code: 'STORE', name: '门店仓' },
];

export const WMS_CORE_LOCATION_TYPE_OPTIONS: WebOption[] = [
  { code: 'NORMAL', name: '普通库位' },
  { code: 'STAGING', name: '收货暂存位' },
  { code: 'DEFECTIVE', name: '不良品库位' },
  { code: 'RETURN', name: '退货库位' },
];

export const WMS_INBOUND_TYPE_OPTIONS: WebOption[] = [
  { code: 'PURCHASE', name: '采购入库' },
  { code: 'RETURN_SUPPLIER', name: '退供入库' },
  { code: 'RETURN_CUSTOMER', name: '客户退货入库' },
];

export const WMS_INBOUND_STATUS_OPTIONS: WebOption[] = [
  { code: 'CREATED', name: '已创建' },
  { code: 'ARRIVED', name: '已到货' },
  { code: 'RECEIVING', name: '收货中' },
  { code: 'COMPLETED', name: '已完成' },
  { code: 'CANCELLED', name: '已取消' },
];

export const WMS_INBOUND_SOURCE_ORDER_TYPE_OPTIONS: WebOption[] = [
  { code: 'PURCHASE_ORDER', name: '采购单' },
  { code: 'RETURN_ORDER', name: '退货单' },
  { code: 'TRANSFER_ORDER', name: '调拨单' },
  { code: 'OTHER', name: '其他' },
];

export const WMS_INBOUND_PARTNER_TYPE_OPTIONS: WebOption[] = [
  { code: 'SUPPLIER', name: '供应商' },
  { code: 'CUSTOMER', name: '客户' },
  { code: 'WAREHOUSE', name: '仓库' },
];

export const WMS_OUTBOUND_TYPE_OPTIONS: WebOption[] = [
  { code: 'SALE', name: '销售出库' },
  { code: 'MATERIAL', name: '领料出库' },
];

export const WMS_OUTBOUND_STATUS_OPTIONS: WebOption[] = [
  { code: 'CREATED', name: '已创建' },
  { code: 'ALLOCATED', name: '已分配' },
  { code: 'PICKING', name: '拣货中' },
  { code: 'CHECKED', name: '已复核' },
  { code: 'SHIPPED', name: '已发货' },
  { code: 'COMPLETED', name: '已完成' },
  { code: 'CANCELLED', name: '已取消' },
];

export const WMS_OUTBOUND_RECEIVER_TYPE_OPTIONS: WebOption[] = [
  { code: 'CUSTOMER', name: '客户' },
  { code: 'DEPARTMENT', name: '部门' },
  { code: 'WAREHOUSE', name: '仓库' },
];

export const WMS_OUTBOUND_PICK_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待拣' },
  { code: 'PICKING', name: '拣货中' },
  { code: 'PICKED', name: '已拣' },
  { code: 'CANCELLED', name: '已取消' },
];

export const WMS_OUTBOUND_CHECK_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待复核' },
  { code: 'CHECKING', name: '复核中' },
  { code: 'PASSED', name: '复核通过' },
  { code: 'FAILED', name: '复核不通过' },
  { code: 'CANCELLED', name: '已取消' },
];

export const WMS_QUALITY_SOURCE_OPTIONS: WebOption[] = [
  { code: 'INBOUND', name: '入库质检' },
  { code: 'IN_STOCK', name: '在库抽检' },
  { code: 'RETURN', name: '退货质检' },
];

export const WMS_QUALITY_RESULT_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待检' },
  { code: 'PASS', name: '合格' },
  { code: 'FAIL', name: '不合格' },
  { code: 'PARTIAL', name: '部分合格' },
];

export const WMS_QUALITY_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待初检' },
  { code: 'HOLD', name: '不合格待处置' },
  { code: 'DISPOSING', name: '处置中' },
  { code: 'CLOSED', name: '已结案' },
];

export const WMS_QUALITY_CLOSE_TYPE_OPTIONS: WebOption[] = [
  { code: 'PASS', name: '合格放行' },
  { code: 'CONCESSION', name: '让步接收' },
  { code: 'SORT', name: '挑选后放行' },
  { code: 'RETURN', name: '退货' },
  { code: 'SCRAP', name: '报废' },
  { code: 'REWORK_DONE', name: '返工后合格' },
];

export const WMS_QUALITY_INSPECTION_RESULT_OPTIONS: WebOption[] = [
  { code: 'PASS', name: '合格' },
  { code: 'FAIL', name: '不合格' },
  { code: 'PARTIAL', name: '部分合格' },
];

export const WMS_QUALITY_INSPECTION_TYPE_OPTIONS: WebOption[] = [
  { code: 'INITIAL', name: '初检' },
  { code: 'RECHECK', name: '复检' },
  { code: 'ARBITRATION', name: '仲裁检验' },
  { code: 'SORT', name: '挑选检验' },
  { code: 'REWORK', name: '返工后复检' },
];

export const WMS_QUALITY_DISPOSITION_TYPE_OPTIONS: WebOption[] = [
  { code: 'RECHECK', name: '复检' },
  { code: 'CONCESSION', name: '让步接收' },
  { code: 'SORT', name: '挑选' },
  { code: 'RETURN', name: '退货' },
  { code: 'SCRAP', name: '报废' },
  { code: 'REWORK', name: '返工' },
];

export const WMS_QUALITY_DISPOSITION_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待审批' },
  { code: 'APPROVED', name: '审批通过待执行' },
  { code: 'REJECTED', name: '审批驳回' },
  { code: 'EXECUTED', name: '已执行' },
  { code: 'CANCELLED', name: '已取消' },
];

export const WMS_STOCK_CHECK_TYPE_OPTIONS: WebOption[] = [
  { code: 'DYNAMIC', name: '动态盘点' },
  { code: 'STATIC', name: '静态盘点' },
];

export const WMS_STOCK_CHECK_SCOPE_TYPE_OPTIONS: WebOption[] = [
  { code: 'WAREHOUSE', name: '全仓' },
  { code: 'ZONE', name: '按库区' },
  { code: 'LOCATION', name: '按库位' },
];

export const WMS_STOCK_CHECK_STATUS_OPTIONS: WebOption[] = [
  { code: 'CREATED', name: '已创建' },
  { code: 'COUNTING', name: '盘点中' },
  { code: 'RECOUNTING', name: '复盘中' },
  { code: 'CONFIRMED', name: '差异已确认' },
  { code: 'COMPLETED', name: '已完成' },
  { code: 'CANCELLED', name: '已取消' },
];

export const WMS_TRANSFER_TYPE_OPTIONS: WebOption[] = [
  { code: 'INTER_WAREHOUSE', name: '跨仓调拨' },
  { code: 'INTER_COMPANY', name: '跨法人调拨' },
];

export const WMS_TRANSFER_STATUS_OPTIONS: WebOption[] = [
  { code: 'CREATED', name: '已创建' },
  { code: 'SHIPPED', name: '已发运' },
  { code: 'IN_TRANSIT', name: '在途中' },
  { code: 'RECEIVED', name: '已收货' },
  { code: 'COMPLETED', name: '已完成' },
  { code: 'CANCELLED', name: '已取消' },
];
