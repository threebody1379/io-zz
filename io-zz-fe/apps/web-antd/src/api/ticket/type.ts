import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
} from '../common';

import { requestClient } from '#/api/request';

/**
 * 工单类型配置模块接口
 * @description 对接 ticket-server /ticket/type/**；
 * 类型绑定分类、默认处理组、默认分配策略和审批流程模板编码。
 */

export interface TicketTypeDTO extends BaseDTO {
  /** 类型编码 */
  code: string;
  /** 类型名称 */
  name: string;
  /** 类型说明 */
  description?: string;
  /** 归属分类 */
  categoryId?: number;
  /** 绑定的流程模板编码 */
  flowTemplateCode?: string;
  /** 默认优先级 */
  defaultPriority?: string;
  /** 默认处理工作组ID */
  defaultWorkGroupId?: number;
  /** 默认处理工作组名称快照 */
  defaultWorkGroupName?: string;
  /** 默认分配策略：MANUAL / LEAST_LOAD */
  defaultDispatchStrategy?: string;
  /** 展示顺序 */
  sort?: number;
  /** 状态 */
  status?: EnableStatus;
}

export interface TicketTypePageQuery extends PageParams {
  code?: string;
  nameLike?: string;
  categoryId?: number;
  status?: EnableStatus;
  /** 列表查询行数上限 */
  limitSize?: number;
}

export interface TicketTypeUpsertParams extends BaseUpsertParams {
  code?: string;
  name?: string;
  description?: string;
  categoryId?: number;
  flowTemplateCode?: string;
  defaultPriority?: string;
  defaultWorkGroupId?: number;
  defaultWorkGroupName?: string;
  defaultDispatchStrategy?: string;
  sort?: number;
  status?: EnableStatus;
}

/** 分页查询 */
export async function getTicketTypePageApi(params: TicketTypePageQuery) {
  return requestClient.post<PageResult<TicketTypeDTO>>('/ticket/type/page', params);
}

/** 详情 */
export async function getTicketTypeDetailApi(id: number) {
  return requestClient.post<TicketTypeDTO>('/ticket/type/detail', { id });
}

/** 列表查询（下拉用） */
export async function getTicketTypeListApi(params?: Partial<TicketTypePageQuery>) {
  return requestClient.post<TicketTypeDTO[]>('/ticket/type/list', params ?? {});
}

/** 新增/修改（幂等 upsert） */
export async function upsertTicketTypeApi(params: TicketTypeUpsertParams) {
  return requestClient.post<{ type: TicketTypeDTO }>('/ticket/type/upsert', params);
}
