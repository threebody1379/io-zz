// 主数据业务域（与 /mdm/** 页面一一对应，对接 mdm-server /api/mdm）
// 网关 /mdm/** 剥掉前缀后落到服务内路径：/material/**、/material-category/** 等。
// 本期只建 barrel 骨架，不导出任何 domain API；后续按资源逐个追加 export * from './xxx'。
