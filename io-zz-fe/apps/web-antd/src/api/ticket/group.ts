// 班组管理 模块接口
// 对接 ticket-server /ticket/group/**（服务域 ticket + 资源 group）
// 约定：POST + JSON body；upsert 幂等；成员为「全量覆盖」
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
} from '../common';

import { requestClient } from '#/api/request';

/** 班组成员（关联表，仅需业务字段，不继承 BaseDTO 审计字段） */
export interface TicketGroupItemDTO {
  id?: number;
  /** 所属班组ID */
  groupId?: number;
  /** 成员用户ID（uc_user.id） */
  userId?: number;
  /** 成员姓名快照 */
  userName?: string;
}

/** 班组实体 */
export interface TicketGroupDTO extends BaseDTO {
  /** 班组编码（按租户唯一，创建后不可修改） */
  code: string;
  /** 班组名称 */
  name: string;
  /** 归属部门（uc_org.id，可选） */
  orgId?: number;
  /** 归属部门名称快照 */
  orgName?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 成员（needMembers=true 时返回） */
  members?: TicketGroupItemDTO[];
}

/** 班组分页查询参数 */
export interface TicketGroupPageQuery extends PageParams {
  /** 班组编码（精确匹配） */
  code?: string;
  /** 班组名称（模糊匹配） */
  name?: string;
  /** 归属部门 */
  orgId?: number;
  /** 状态 */
  status?: EnableStatus;
}

/**
 * 班组新增/修改参数
 * - 仅业务字段 + 可选 id；审计字段不传
 * - items 为成员全量覆盖：不传表示不改成员，传空数组表示清空
 */
export interface TicketGroupUpsertParams extends BaseUpsertParams {
  code: string;
  name: string;
  orgId?: number;
  orgName?: string;
  status?: EnableStatus;
  items?: TicketGroupItemDTO[];
}

/** 分页查询 */
export async function getTicketGroupPageApi(params: TicketGroupPageQuery) {
  return requestClient.post<PageResult<TicketGroupDTO>>('/ticket/group/page', params);
}

/** 列表（不分页，下拉/选择用，默认 limit 200） */
export async function getTicketGroupListApi(
  params?: Omit<TicketGroupPageQuery, 'page' | 'pageSize'> & {
    limitSize?: number;
  },
) {
  return requestClient.post<TicketGroupDTO[]>('/ticket/group/list', params ?? {});
}

/** 详情（含成员） */
export async function getTicketGroupDetailApi(id: number) {
  return requestClient.post<TicketGroupDTO>('/ticket/group/detail', { id });
}

/** 新增/修改（幂等 upsert，成员全量覆盖） */
export async function upsertTicketGroupApi(params: TicketGroupUpsertParams) {
  return requestClient.post<{ group: TicketGroupDTO }>('/ticket/group/upsert', params);
}
