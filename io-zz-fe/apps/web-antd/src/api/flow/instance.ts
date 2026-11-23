import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';
import type { InstanceTaskDTO } from './instance-task';
import type { TemplateDTO } from './template';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/**
 * 流程实例（申请单）模块接口
 * @description 对接 flow-server /instance/**：
 * - 发起（/start）按模板启动 Flowable 流程实例，表单数据同时作为流程变量
 * - 「我的申请」按 applicantPersonId（当前登录用户ID）查询，详情带 needTasks=true 返回审批流水
 * - 撤销（/cancel）仅发起人本人、审批中的实例可操作
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 * - 新增/编辑不传任何审计字段（创建人/时间、修改人/时间等），由后端从登录上下文注入
 */

/** web-options 缓存路径 */
const INSTANCE_OPTIONS_PATH = '/flow/instance/web-options';

/** 流程实例状态（对应后端 Instance.Status） */
export type InstanceStatus =
  | 'APPROVED'
  | 'CANCELLED'
  | 'REJECTED'
  | 'RUNNING';

/** 流程实例（申请单） */
export interface InstanceDTO extends BaseDTO {
  /** 申请单号（系统生成，租户内唯一） */
  code?: string;
  /** 表单数据快照（发起时提交的值，同时作为流程变量） */
  formData?: null | Record<string, unknown>;
  /** Flowable 流程定义ID */
  flowableDefId?: null | string;
  /** Flowable 流程实例ID */
  flowableProcessInstanceId?: string;
  /** 发起时使用的表单ID */
  formId?: null | number;
  /** 发起人ID */
  applicantPersonId?: number;
  /** 发起人姓名 */
  applicantPersonName?: string;
  /** 发起人机构ID */
  orgId?: null | number;
  /** 发起人机构名称 */
  orgName?: null | string;
  /** 结束时间（通过 / 驳回 / 撤销时回填） */
  endTime?: null | string;
  /** 发起时间 */
  startTime?: string;
  /** 实例状态 */
  status?: InstanceStatus;
  /** 流程模板ID */
  templateId?: number;
  /** 流程编码（模板快照） */
  templateCode?: string;
  /** 流程名称（模板快照） */
  templateName?: string;
  /** 申请标题 */
  title?: string;
  /** 审批流水（详情接口 needTasks=true 时返回，按办理顺序） */
  tasks?: InstanceTaskDTO[];
}

/** 流程实例列表查询参数（POST /instance/list，对应后端 ListReq） */
export interface InstanceQuery {
  /** 实例 ID 集合（IN 查询） */
  ids?: number[];
  /** 实例 ID */
  id?: number;
  /** 流程模板ID */
  templateId?: number;
  /** 申请单号（精确匹配） */
  code?: string;
  /** 申请标题（模糊匹配） */
  titleLike?: string;
  /** 实例状态 */
  status?: InstanceStatus;
  /** 发起人ID（「我的申请」传当前登录用户ID） */
  applicantPersonId?: number;
  /** 是否返回审批流水（详情页传 true） */
  needTasks?: boolean;
  /** 查询行数上限（后端默认 200） */
  limitSize?: number;
}

/** 流程实例分页查询参数 */
export interface InstancePageQuery extends PageParams {
  /** 流程模板ID */
  templateId?: number;
  /** 申请单号（精确匹配） */
  code?: string;
  /** 申请标题（模糊匹配） */
  titleLike?: string;
  /** 实例状态 */
  status?: InstanceStatus;
  /** 发起人ID（「我的申请」传当前登录用户ID） */
  applicantPersonId?: number;
  /** 是否返回审批流水（列表展示「当前审批」时传 true） */
  needTasks?: boolean;
}

/**
 * 发起流程参数
 * @description 仅业务字段；审计字段一律不传（由后端注入）。
 * formData 为表单各字段的值（按 FormItem.code 为键），同步作为流程变量。
 */
export interface StartInstanceParams extends BaseUpsertParams {
  /** 流程模板ID（必须已启用且已发布） */
  templateId: number;
  /** 申请标题 */
  title: string;
  /** 表单数据（按字段编码为键；流程无表单时可不传） */
  formData?: Record<string, unknown>;
}

/**
 * 流程实例字典（web-options）
 * @description POST /instance/web-options，返回 { statuses }
 */
async function instanceWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(INSTANCE_OPTIONS_PATH);
}

/**
 * 可发起的流程列表
 * @description POST /instance/startable：已启用、已发布、非「只能系统发起」的流程模板
 */
export async function getStartableTemplatesApi() {
  return requestClient.post<TemplateDTO[]>('/flow/instance/startable', {});
}

/**
 * 发起流程
 * @description POST /instance/start：启动 Flowable 流程实例并生成首个节点待办
 */
export async function startInstanceApi(params: StartInstanceParams) {
  return requestClient.post<{ instance: InstanceDTO }>(
    '/flow/instance/start',
    params,
  );
}

/**
 * 分页查询流程实例
 * @description POST /instance/page
 */
export async function getInstancePageApi(params: InstancePageQuery) {
  return requestClient.post<PageResult<InstanceDTO>>(
    '/flow/instance/page',
    params,
  );
}

/**
 * 流程实例列表
 * @description POST /instance/list
 */
export async function getInstanceListApi(params?: InstanceQuery) {
  return requestClient.post<InstanceDTO[]>(
    '/flow/instance/list',
    params ?? {},
  );
}

/**
 * 流程实例详情
 * @description POST /instance/detail：needTasks=true 时返回审批流水
 */
export async function getInstanceDetailApi(id: number) {
  return requestClient.post<InstanceDTO>(
    '/flow/instance/detail',
    { id, needTasks: true },
  );
}

/**
 * 撤销申请
 * @description POST /instance/cancel：仅发起人本人、审批中的实例可撤销
 */
export async function cancelInstanceApi(id: number) {
  return requestClient.post<{ instance: InstanceDTO }>(
    '/flow/instance/cancel',
    { id },
  );
}

/** 实例状态内置兜底字典 */
const INSTANCE_STATUS_OPTIONS: WebOption[] = [
  { code: 'RUNNING', name: '审批中' },
  { code: 'APPROVED', name: '已通过' },
  { code: 'REJECTED', name: '已驳回' },
  { code: 'CANCELLED', name: '已撤销' },
];

/**
 * 流程实例状态下拉选项
 * @description 优先取 /instance/web-options（已缓存），不可用则用内置兜底字典
 */
export function getInstanceStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(INSTANCE_OPTIONS_PATH, instanceWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : INSTANCE_STATUS_OPTIONS,
    )
    .catch(() => INSTANCE_STATUS_OPTIONS);
}
