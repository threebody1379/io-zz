// agent 业务域模块（对接 agent-server，请求走 /api/agent/** 代理到 http://localhost:8093）
// @description 与 /agent/** 页面一一对应（agent 与 system 平级）。请求路径以 /agent 开头，
//   代理层剥掉 /api/agent 后转发 agent-server；鉴权复用 iam 登录令牌。
// 模型域（model）：模型厂商（vendor）→ 凭证（credential，原 provider）→ 模型（model）三级从属；
// 凭证配置单一 apiKey，不再有独立密钥模块。
// MCP Server（mcp-server）及其挂载的工具（mcp-tool）。
// 页面从 `#/api` 顶层统一取类型与函数。

export * from './model/credential';
export * from './model/model';
export * from './model/vendor';
export * from './mcp/server';
export * from './mcp/tool';
export * from './agent/dsl';
// 技能域：用户技能（skill/index）、技能-工具绑定（skill/skill-tool）、
// 智能体-技能绑定（skill/agent-skill）
// 知识域（rag/knowledge）：知识库 / 知识文档 / 知识数据源 / 知识集合
export * from './rag';
export * from './skill';
export * from './skill/skill-tool';
export * from './skill/agent-skill';
export * from './agent/tool';
export * from './tool/inner-tool';
export * from './tool/tool';
// 用户会话（agent-user-session）与用户消息（agent-user-msg）：历史会话回看
export * from './session';
export * from './chat';
