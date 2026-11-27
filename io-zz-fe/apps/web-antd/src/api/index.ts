// 通用模块（跨业务共享，置于 api 根层）：鉴权、公共类型、应用配置与字典工具
export * from './auth';
export * from './common';
export * from './config';

// 业务模块
export * from './system';

// agent 业务域模块（与 /agent/** 页面一一对应，对接 agent-server /api/agent）
export * from './agent';

// 流程业务域模块（与 /flow/** 页面一一对应，对接 flow-server /api/flow）
export * from './flow';

// 电商业务域模块（与 /ecs/** 页面一一对应，对接 ecs-server /api/ecs）
export * from './ecs';

// 报表业务域模块（与 /report/** 页面一一对应，对接 report-server /api/report）
export * from './report';

// 工单系统模块（与 /ticket/** 页面一一对应，对接 ticket-server /api/ticket）
export * from './ticket';

// foundation 基础主档（跨业务通用：分类 / 扩展属性，对接 mdm-server /api/mdm）
export * from './foundation';

// 主数据业务域模块（与 /mdm/** 页面一一对应，对接 mdm-server /api/mdm）
export * from './mdm';

// SNS 业务域模块（与 /sns/** 页面一一对应，对接 sns-server /api/sns；当前为空骨架）
export * from './sns';

// 仓储业务域模块（与 /wms/** 页面一一对应，对接 wms-server /api/wms）
export * from './wms';

// 会员中心域（对接 member-server /api/member）：导出名与 ecs/member 相同，
// 为避免顶层 barrel 重复导出，页面从 `#/api/member` 引入，不在本文件再导出。

// 报表对外分享（对接 report-server /share/**，含免登录公开端点）
export * from './report/share';
