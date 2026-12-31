import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
} from '../common';

import { requestClient } from '#/api/request';

/**
 * SLA 时限配置模块接口
 * @description 对接 ticket-server /ticket/sla-config/**；
 * 按分类 + 优先级匹配，categoryId/priority 为空表示兜底配置。
 */

export interface TicketSlaConfigDTO extends BaseDTO {
  /** 工单分类；为空匹配所有分类 */
  categoryId?: number;
  /** 工单优先级；为空匹配所有优先级 */
  priority?: string;
  /** 首次响应时限（分钟） */
  responseMinutes: number;
  /** 解决时限（分钟） */
  resolveMinutes: number;
  /** 预警阈值（百分比） */
  warnPercent: number;
  /** 升级阈值（百分比） */
  escalatePercent: number;
  /** 状态 */
  status?: EnableStatus;
}

export interface TicketSlaConfigPageQuery extends PageParams {
  categoryId?: number;
  priority?: string;
  status?: EnableStatus;
}

export interface TicketSlaConfigUpsertParams extends BaseUpsertParams {
  categoryId?: number;
  priority?: string;
  responseMinutes: number;
  resolveMinutes: number;
  warnPercent: number;
  escalatePercent: number;
  status?: EnableStatus;
}

/** 分页查询 */
export async function getTicketSlaConfigPageApi(params: TicketSlaConfigPageQuery) {
  return requestClient.post<PageResult<TicketSlaConfigDTO>>(
    '/ticket/sla-config/page',
    params,
  );
}

/** 列表查询 */
export async function getTicketSlaConfigListApi(params?: TicketSlaConfigPageQuery) {
  return requestClient.post<TicketSlaConfigDTO[]>(
    '/ticket/sla-config/list',
    params ?? {},
  );
}

/** 新增/修改（幂等 upsert） */
export async function upsertTicketSlaConfigApi(params: TicketSlaConfigUpsertParams) {
  return requestClient.post<{ config: TicketSlaConfigDTO }>(
    '/ticket/sla-config/upsert',
    params,
  );
}
