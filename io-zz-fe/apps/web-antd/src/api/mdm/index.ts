// 主数据业务域接口（对接 mdm-server /api/mdm）：客户 / 人员 / 物料 / 行政区划 / 供应商 / 计量单位
// 通用分类 / 属性已迁至 api/foundation，仍可通过 #/api 根桶统一导入
export * from './customer';
export * from './material';
export * from './org';
export * from './person';
export * from './region';
export * from './supplier';
export * from './unit';
