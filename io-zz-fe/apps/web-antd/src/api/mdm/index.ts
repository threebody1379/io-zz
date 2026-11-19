// 主数据业务域（与 /mdm/** 页面一一对应，对接 mdm-server /api/mdm）
// 网关 /mdm/** 剥掉前缀后落到服务内路径：/material/**、/material-category/**、/material-attr/**、/unit/**、/region/**、/supplier/**、/supplier-category/**。
export * from './material';
export * from './region';
export * from './material-attr';
export * from './material-category';
export * from './unit';
export * from './supplier';
export * from './supplier-category';
