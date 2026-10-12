import type { PageParams, PageResult } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 内置工具（inner-tool）接口：对接 agent-server /tools/inner/page（代理前缀 /api/agent → http://localhost:8093）
 * @description 内置工具来源：容器内全部 ToolCallbackProvider（内置 + 自定义 + 第三方扩展），运行时在内存中聚合、模拟分页。
 * - 仅分页查询（POST /tools/inner/page），无 upsert / detail / web-options，列表只读
 * - 后端 PageReq 仅含 page/pageSize/sort，不做关键字检索
 * - ToolInfo.inputJsonSchema 为 JSON Schema 的 toString 字符串（非对象）
 */
export interface InnerToolInfo {
  /** 工具名称 */
  toolName?: string;
  /** 工具描述 */
  description?: string;
  /** 入参 JSON Schema（后端以字符串形式返回，toString 后的 JSON） */
  inputJsonSchema?: string;
  /** 提供方类名（如某 ToolCallbackProvider 实现的 SimpleName） */
  providerClass?: string;
}

/** 内置工具分页查询条件（仅分页参数，后端不做关键字检索） */
export type InnerToolPageQuery = PageParams;

/** 分页查询内置工具 */
export async function getInnerToolPageApi(params: InnerToolPageQuery) {
  return requestClient.post<PageResult<InnerToolInfo>>(
    '/agent/tools/inner/page',
    params,
  );
}
