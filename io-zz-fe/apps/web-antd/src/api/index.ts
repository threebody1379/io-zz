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
