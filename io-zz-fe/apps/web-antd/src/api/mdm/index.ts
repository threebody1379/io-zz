// 主数据业务域中仅物料相关的接口（对接 mdm-server /api/mdm）
// 通用分类 / 属性已迁至 api/foundation，仍可通过 #/api 根桶统一导入
export * from './material';
export * from './region';
export * from './unit';
export * from './supplier';
