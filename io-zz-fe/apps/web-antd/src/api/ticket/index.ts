// 工单系统模块（对接 ticket-server /ticket/ticket/**）
export * from './ticket';

// 工单分类模块（对接 ticket-server /ticket/category/**，动态维护，不再使用枚举）
export * from './category';

// 工单类型配置模块（对接 ticket-server /ticket/type/**）
export * from './type';

// SLA 时限配置模块（对接 ticket-server /ticket/sla-config/**）
export * from './sla-config';

// 工单沟通记录模块（对接 ticket-server /ticket/communication/**）
export * from './communication';
