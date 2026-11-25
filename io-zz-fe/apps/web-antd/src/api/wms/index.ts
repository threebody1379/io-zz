// 仓储（WMS）业务域（与 /wms/** 页面一一对应，对接 wms-server /api/wms）
// 页面从 `#/api` 顶层统一取类型与函数。
// 类型与函数按域使用 WmsCore（库存基础）/ WmsInbound（入库单）/ WmsOutbound（出库单）前缀，
// 避免与 ecs-server 内嵌库存（WmsInventoryDTO 等）重名。
export * from './enums';
export * from './inbound';
export * from './location';
export * from './lpn';
export * from './outbound';
export * from './quality';
export * from './stock';
export * from './stock-check';
export * from './stock-freeze';
export * from './stock-policy';
export * from './stock-record';
export * from './transfer';
export * from './warehouse';
export * from './zone';
