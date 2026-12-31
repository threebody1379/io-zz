import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/**
 * 工作组（用户组）模块接口
 * @description 对接 flow-server /work-group/**：
 * - 工作组是流程设计器「审批人规则 = 工作组」的数据来源，设计态只存组ID，
 *   运行期由后端 WflowAssigneeExpression 展开为候选审批人（`${wflowAssignee.usersOfGroups(...)}`）
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传
 * - code 精确匹配（创建后不可修改）、nameLike 模糊匹配、status 为 EnableEnum（ENABLE/DISABLE）
 * - upsert 幂等：带 id 更新，不带 id 新增；members 为全量覆盖（不传表示不改成员，传空数组表示清空）
 * - 新增/编辑不传任何审计字段，由后端从登录上下文注入
 */

/** web-options 缓存路径 */
const WORK_GROUP_OPTIONS_PATH = '/flow/work-group/web-options';

/** 工作组成员（关联表，仅业务字段） */
export interface WorkGroupMemberDTO {
  id?: number;
  /** 所属工作组ID */
  groupId?: number;
  /** 成员账号ID（iam_account.id） */
  personId?: number;
  /** 成员姓名快照 */
  personName?: string;
}

/** 工作组实体 */
export interface WorkGroupDTO extends BaseDTO {
  /** 工作组编码（租户内唯一，新增可留空由后端生成） */
  code?: string;
  /** 工作组名称 */
  name: string;
  /** 工作组说明 */
  description?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（仅 ENABLE 的工作组参与审批人解析） */
  status?: EnableStatus;
  /** 成员（needMembers=true 时返回） */
  members?: WorkGroupMemberDTO[];
}

/** 工作组查询参数（后端 ListReq） */
export interface WorkGroupQuery {
  /** 工作组ID */
  id?: number;
  /** 工作组编码（精确匹配） */
  code?: string;
  /** 工作组名称（模糊匹配） */
  nameLike?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 是否返回成员 */
  needMembers?: boolean;
  /** 查询行数上限（默认 200） */
  limitSize?: number;
}

/** 工作组分页查询参数 */
export interface WorkGroupPageQuery extends PageParams, WorkGroupQuery {}

/**
 * 工作组新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * members 为全量覆盖：不传表示不改成员，传空数组表示清空，传集合表示替换。
 */
export interface WorkGroupUpsertParams extends BaseUpsertParams {
  /** 工作组编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 工作组名称（必填） */
  name: string;
  /** 工作组说明 */
  description?: string;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 成员（全量覆盖） */
  members?: WorkGroupMemberDTO[];
}

/**
 * 字典（web-options）
 * @description POST /work-group/web-options，返回 { features, statuses }
 */
async function workGroupWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(WORK_GROUP_OPTIONS_PATH);
}

/**
 * 分页查询工作组
 * @description POST /flow/work-group/page
 */
export async function getWorkGroupPageApi(params: WorkGroupPageQuery) {
  return requestClient.post<PageResult<WorkGroupDTO>>(
    '/flow/work-group/page',
    params,
  );
}

/**
 * 工作组列表（不分页，设计器选择 / 下拉用）
 * @description POST /flow/work-group/list
 */
export async function getWorkGroupListApi(params?: WorkGroupQuery) {
  return requestClient.post<WorkGroupDTO[]>(
    '/flow/work-group/list',
    params ?? {},
  );
}

/**
 * 工作组详情（含成员）
 * @description POST /flow/work-group/detail
 */
export async function getWorkGroupDetailApi(id: number) {
  return requestClient.post<WorkGroupDTO>('/flow/work-group/detail', { id });
}

/**
 * 新增/修改工作组（幂等 upsert，成员全量覆盖）
 * @description POST /flow/work-group/upsert
 */
export async function upsertWorkGroupApi(params: WorkGroupUpsertParams) {
  return requestClient.post<{ group: WorkGroupDTO }>(
    '/flow/work-group/upsert',
    params,
  );
}

/**
 * 工作组状态下拉选项
 * @description 优先取 /work-group/web-options（已缓存），不可用则用内置兜底字典
 */
export function getWorkGroupStatusOptions(): Promise<WebOption[]> {
  const WORK_GROUP_STATUS_OPTIONS: WebOption[] = [
    { code: 'ENABLE', name: '启用' },
    { code: 'DISABLE', name: '禁用' },
  ];
  return cachedWebOptions(WORK_GROUP_OPTIONS_PATH, workGroupWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : WORK_GROUP_STATUS_OPTIONS,
    )
    .catch(() => WORK_GROUP_STATUS_OPTIONS);
}
