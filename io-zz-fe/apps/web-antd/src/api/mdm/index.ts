// 主数据业务域接口（对接 mdm-server /api/mdm）：客户 / 合同 / 人员 / 物料 / SKU / 品牌 / 行政区划 / 供应商 / 店铺 / 计量单位
// 通用分类 / 属性已迁至 api/foundation，仍可通过 #/api 根桶统一导入
export * from './contract';
export * from './customer';
export * from './material';
export * from './material-brand';
export * from './material-sku';
export * from './org';
export * from './person';
export * from './region';
export * from './store';
export * from './supplier';
export * from './unit';
