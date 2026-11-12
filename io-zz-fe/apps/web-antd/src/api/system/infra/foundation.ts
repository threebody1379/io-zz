import type { WebOption } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 基础设施公共接口（foundation 包）
 * @description 对接 infra-server /be/server/**（基础设施域，代理前缀 /api/infra）：
 * - /be/server/list 返回注册中心全部后端服务名，供 config、seqno 等模块的「归属服务」下拉复用
 * - 返回 WebOption[]，code = name = 服务名；注册中心不可用时返回空数组
 * @note 服务列表是动态数据，不做本地缓存；调用方自行处理加载失败与「原服务已下线」的回显
 */

/** 后端服务名选项（POST /be/server/list） */
export async function getFoundationOwnerOptionsApi(): Promise<WebOption[]> {
  return requestClient.post<WebOption[]>('/infra/be/server/list', {});
}
