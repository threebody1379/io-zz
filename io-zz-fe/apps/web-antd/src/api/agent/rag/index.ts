// 知识域（rag/knowledge）：知识库 / 知识文档 / 知识数据源 / 知识集合 四个子域
// 对接 agent-server /rag/knowledge/**（代理前缀 /api/agent → http://localhost:8093），接口定义见 §8 AGENT.md。

export * from './knowledge';
export * from './document';
export * from './data-source';
export * from './collection';
