import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';
import type { InstanceDTO } from './instance';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/**
 * 流程审批任务（办理记录）模块接口
 * @description 对接 flow-server /instance-task/**：
 * - 「待办审批 / 已办」按 mine=true + assigneeId（当前登录用户ID）查询，
 *   语义为 assignee = 我 或 公共待办（未指定审批人，任一用户可签收办理）
 * - 审批（/approve）：同意推进流程 / 驳回终止流程，需传办理动作与审批意见
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 */

/** web-options 缓存路径 */
const INSTANCE_TASK_OPTIONS_PATH = '/flow/instance-task/web-options';

/** 审批任务状态（对应后端 InstanceTask.Status） */
export type InstanceTaskStatus = 'CANCELLED' | 'DONE' | 'PENDING';

/** 办理动作（对应后端 InstanceTask.Action） */
export type InstanceTaskAction = 'APPROVED' | 'REJECTED';

/** 表单字段权限（办理人节点） */
export type FormFieldPermission = 'EDIT' | 'HIDDEN' | 'READONLY' | 'REQUIRED';

/** 审批任务（办理记录） */
export interface InstanceTaskDTO extends BaseDTO {
  /** 办理动作 */
  action?: InstanceTaskAction;
  /**
   * 当前节点的表单字段权限（仅待办任务返回，办理人节点才有值）
   * @description 字段编码 → EDIT / REQUIRED / HIDDEN，未出现的字段为只读
   */
  formPermissions?: Record<string, FormFieldPermission>;
  /** 审批人ID（公共待办为空；办理后回填实际办理人） */
  assigneeId?: null | number;
  /** 审批人姓名 */
  assigneeName?: null | string;
  /** 审批意见 */
  comment?: string;
  /** 办理时间 */
  dealTime?: null | string;
  /** Flowable 任务ID */
  flowableTaskId?: string;
  /** 流程实例ID */
  instanceId?: number;
  /** 所属流程实例摘要（needInstance=true 时返回） */
  instance?: InstanceDTO;
  /** 流程节点ID（Flowable taskDefinitionKey） */
  nodeId?: string;
  /** 流程节点名称 */
  nodeName?: string;
  /** 任务状态 */
  status?: InstanceTaskStatus;
}

/** 审批任务列表查询参数（POST /instance-task/list，对应后端 ListReq） */
export interface InstanceTaskQuery {
  /** 任务 ID 集合（IN 查询） */
  ids?: number[];
  /** 任务 ID */
  id?: number;
  /** 流程实例ID */
  instanceId?: number;
  /** 任务状态 */
  status?: InstanceTaskStatus;
  /** 办理动作 */
  action?: InstanceTaskAction;
  /** 审批人ID（精确匹配） */
  assigneeId?: number;
  /** 是否只看「我的」：assignee = 我 或 公共待办 */
  mine?: boolean;
  /** 是否返回所属流程实例摘要 */
  needInstance?: boolean;
  /** 查询行数上限（后端默认 200） */
  limitSize?: number;
}

/** 审批任务分页查询参数 */
export interface InstanceTaskPageQuery extends PageParams {
  /** 流程实例ID */
  instanceId?: number;
  /** 任务状态 */
  status?: InstanceTaskStatus;
  /** 办理动作 */
  action?: InstanceTaskAction;
  /** 审批人ID（精确匹配） */
  assigneeId?: number;
  /** 是否只看「我的」：assignee = 我 或 公共待办 */
  mine?: boolean;
  /** 是否返回所属流程实例摘要 */
  needInstance?: boolean;
}

/**
 * 审批办理参数
 * @description 仅业务字段；审计字段一律不传（由后端注入）。
 */
export interface ApproveInstanceTaskParams {
  /** 审批任务ID（flow_instance_task.id） */
  id: number;
  /** 办理动作：APPROVED 同意 / REJECTED 驳回 */
  action: InstanceTaskAction;
  /** 审批意见（驳回时建议填写） */
  comment?: string;
  /**
   * 办理人节点修改的表单字段（字段编码 → 值）
   * @description 仅节点配置了可编辑/必填权限的字段生效，其余由后端忽略
   */
  formData?: Record<string, unknown>;
}

/**
 * 审批任务字典（web-options）
 * @description POST /instance-task/web-options，返回 { statuses, actions }
 */
async function instanceTaskWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(INSTANCE_TASK_OPTIONS_PATH);
}

/**
 * 分页查询审批任务
 * @description POST /instance-task/page
 */
export async function getInstanceTaskPageApi(params: InstanceTaskPageQuery) {
  return requestClient.post<PageResult<InstanceTaskDTO>>(
    '/flow/instance-task/page',
    params,
  );
}

/**
 * 审批任务列表
 * @description POST /instance-task/list：传 instanceId 查某申请单的审批流水
 */
export async function getInstanceTaskListApi(params?: InstanceTaskQuery) {
  return requestClient.post<InstanceTaskDTO[]>(
    '/flow/instance-task/list',
    params ?? {},
  );
}

/**
 * 审批任务详情
 * @description POST /instance-task/detail：needInstance=true 时返回申请单与表单数据
 */
export async function getInstanceTaskDetailApi(id: number) {
  return requestClient.post<InstanceTaskDTO>('/flow/instance-task/detail', {
    id,
    needInstance: true,
  });
}

/**
 * 审批办理（同意 / 驳回）
 * @description POST /instance-task/approve：同意推进流程（走完所有节点后实例置为已通过），
 * 驳回终止流程实例（实例置为已驳回）
 */
export async function approveInstanceTaskApi(params: ApproveInstanceTaskParams) {
  return requestClient.post<{ task: InstanceTaskDTO }>(
    '/flow/instance-task/approve',
    params,
  );
}

/** 任务状态内置兜底字典 */
const INSTANCE_TASK_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待审批' },
  { code: 'DONE', name: '已办理' },
  { code: 'CANCELLED', name: '已取消' },
];

/** 办理动作内置兜底字典 */
const INSTANCE_TASK_ACTION_OPTIONS: WebOption[] = [
  { code: 'APPROVED', name: '同意' },
  { code: 'REJECTED', name: '驳回' },
];

/**
 * 审批任务状态下拉选项
 * @description 优先取 /instance-task/web-options（已缓存），不可用则用内置兜底字典
 */
export function getInstanceTaskStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(INSTANCE_TASK_OPTIONS_PATH, instanceTaskWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : INSTANCE_TASK_STATUS_OPTIONS,
    )
    .catch(() => INSTANCE_TASK_STATUS_OPTIONS);
}

/**
 * 办理动作下拉选项
 * @description 优先取 /instance-task/web-options（已缓存），不可用则用内置兜底字典
 */
export function getInstanceTaskActionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(INSTANCE_TASK_OPTIONS_PATH, instanceTaskWebOptionsApi)
    .then((groups) =>
      groups.actions?.length ? groups.actions : INSTANCE_TASK_ACTION_OPTIONS,
    )
    .catch(() => INSTANCE_TASK_ACTION_OPTIONS);
}
