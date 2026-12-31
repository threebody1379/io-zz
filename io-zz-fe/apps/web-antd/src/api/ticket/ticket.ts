// 工单 模块接口
// 对接 ticket-server /ticket/ticket/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';
import { cachedWebOptions } from '../common';

/** web-options 缓存路径（第一 /ticket 为服务路由前缀，第二 /ticket 为资源根） */
const OPTIONS_PATH = '/ticket/ticket/web-options';

/** 分类字典路径：分类为动态维护的表，由 /ticket/category/web-options 提供 */
const CATEGORY_OPTIONS_PATH = '/ticket/category/web-options';

/** 分类下拉项：code 为 ticket_category.id */
export interface TicketCategoryOption {
  code: number;
  name: string;
}

/** 工单 实体 */
export interface TicketDTO extends BaseDTO {
  /** 工单编号（按租户唯一，创建后不可修改） */
  code: string;
  /** 标题 */
  title: string;
  /** 内容/描述 */
  content?: string;
  /** 发起工单的业务类型（业务侧大写代码，如 ORDER 订单） */
  bizType?: string;
  /** 发起工单的业务单号（如订单号） */
  bizNo?: string;
  /** 工单类型ID */
  typeId?: number;
  /** 工单类型名称快照 */
  typeName?: string;
  /** 分类ID（ticket_category.id） */
  categoryId?: number;
  /** 优先级代码（Priority：LOW/NORMAL/HIGH/URGENT） */
  priority?: string;
  /** 状态代码（Status：PENDING/PROCESSING/APPROVING/RESOLVED/CLOSED） */
  status?: string;
  /** 处理人ID */
  assigneePersonId?: number;
  /** 处理人姓名 */
  assigneePersonName?: string;
  /** 联系人 */
  contact?: string;
  /** 联系电话（加密存储，前端脱敏展示） */
  phone?: string;
  /** 关联的流程实例ID（flow_instance.id），空表示未挂接审批流 */
  flowInstanceId?: number;
  /** 流程实例状态快照：RUNNING / APPROVED / REJECTED / CANCELLED */
  flowStatus?: string;
  /** 处理工作组ID（flow_work_group.id），空表示未分派到工作组 */
  handleWorkGroupId?: number;
  /** 处理工作组名称快照 */
  handleWorkGroupName?: string;
  /** SLA 档案；null/undefined 表示该工单未匹配到 SLA 配置 */
  sla?: TicketSlaInfo;
}

/** 工单 SLA 档案（ticket_sla，与工单一对一） */
export interface TicketSlaInfo {
  id: number;
  ticketId: number;
  /** 命中并快照的 SLA 配置ID */
  configId?: number;
  /** 等级：NORMAL/WARN/URGENT/BREACH/MET/MISSED */
  level?: string;
  /** 创建时快照的响应时限（分钟） */
  responseMinutes?: number;
  /** 创建时快照的解决时限（分钟） */
  resolveMinutes?: number;
  /** 创建时快照的预警阈值（百分比） */
  warnPercent?: number;
  /** 创建时快照的升级阈值（百分比） */
  escalatePercent?: number;
  /** 计时起点（工单创建时刻） */
  startTime?: string;
  /** 首次响应截止时间（响应后保留用于统计） */
  respondDeadline?: string;
  /** 解决截止时间 */
  resolveDeadline?: string;
  /** 首次响应时间 */
  respondTime?: string;
  /** 解决时间 */
  resolveTime?: string;
  /** 暂停开始时间；非空表示暂停中 */
  pausedAt?: string;
  /** 累计暂停毫秒数 */
  pausedMillis?: number;
}

/** 工单 分页查询参数 */
export interface TicketPageQuery extends PageParams {
  /** 工单编号（精确匹配） */
  code?: string;
  /** 业务类型（精确匹配，如 ORDER） */
  bizType?: string;
  /** 业务单号（精确匹配，如订单号） */
  bizNo?: string;
  /** 标题（模糊匹配） */
  title?: string;
  /** 分类ID */
  categoryId?: number;
  /** 优先级代码 */
  priority?: string;
  /** 状态代码 */
  status?: string;
  /** SLA 等级代码 */
  slaLevel?: string;
  /** 处理人ID */
  assigneePersonId?: number;
}

/** 工单 新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface TicketUpsertParams extends BaseUpsertParams {
  code: string;
  title: string;
  content?: string;
  /** 发起工单的业务类型（业务侧大写代码，如 ORDER） */
  bizType?: string;
  /** 发起工单的业务单号（如订单号） */
  bizNo?: string;
  typeId?: number;
  categoryId?: number;
  priority?: string;
  status?: string;
  assigneePersonId?: number;
  assigneePersonName?: string;
  /** 处理工作组ID（派到组后再认领） */
  handleWorkGroupId?: number;
  /** 处理工作组名称快照 */
  handleWorkGroupName?: string;
  contact?: string;
  phone?: string;
}

/** 工单 字典（web-options） */
async function ticketWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getTicketPageApi(params: TicketPageQuery) {
  return requestClient.post<PageResult<TicketDTO>>('/ticket/ticket/page', params);
}

/** 详情 */
export async function getTicketDetailApi(id: number) {
  return requestClient.post<TicketDTO>('/ticket/ticket/detail', { id });
}

/** 新增/修改返回结果：自动分派失败时工单保持待认领 */
export interface TicketUpsertResult {
  ticket: TicketDTO;
  autoAssignFailed?: boolean;
  autoAssignMessage?: string;
}

/** 新增/修改（幂等 upsert） */
export async function upsertTicketApi(params: TicketUpsertParams) {
  return requestClient.post<TicketUpsertResult>('/ticket/ticket/upsert', params);
}

/** 内置兜底字典（与后端枚举 desc 对齐） */
const TICKET_PRIORITY_OPTIONS: WebOption[] = [
  { code: 'LOW', name: '低' },
  { code: 'NORMAL', name: '普通' },
  { code: 'HIGH', name: '高' },
  { code: 'URGENT', name: '紧急' },
];

const TICKET_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待处理' },
  { code: 'PROCESSING', name: '处理中' },
  { code: 'APPROVING', name: '审批中' },
  { code: 'RESOLVED', name: '已解决' },
  { code: 'CLOSED', name: '已关闭' },
];

const TICKET_SLA_LEVEL_OPTIONS: WebOption[] = [
  { code: 'NORMAL', name: '正常' },
  { code: 'WARN', name: '预警' },
  { code: 'URGENT', name: '升级' },
  { code: 'BREACH', name: '超时' },
  { code: 'MET', name: '达标' },
  { code: 'MISSED', name: '未达标' },
];

/** 优先级下拉选项（web-options 缓存，含内置兜底） */
export function getTicketPriorityOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, ticketWebOptionsApi)
    .then((groups) => (groups.priorities?.length ? groups.priorities : TICKET_PRIORITY_OPTIONS))
    .catch(() => TICKET_PRIORITY_OPTIONS);
}

/** 状态下拉选项（web-options 缓存，含内置兜底） */
export function getTicketStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, ticketWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : TICKET_STATUS_OPTIONS))
    .catch(() => TICKET_STATUS_OPTIONS);
}

/** 分类字典（web-options） */
async function ticketCategoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(CATEGORY_OPTIONS_PATH);
}

/** 分类下拉选项（动态分类表，不再使用枚举兜底） */
export function getTicketCategoryOptions(): Promise<TicketCategoryOption[]> {
  return cachedWebOptions(CATEGORY_OPTIONS_PATH, ticketCategoryWebOptionsApi)
    .then((groups) =>
      (groups.categories ?? []).map((item) => ({
        code: Number(item.code),
        name: item.name,
      })),
    )
    .catch(() => []);
}

/** SLA 等级下拉选项（web-options 缓存，含内置兜底） */
export function getTicketSlaLevelOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, ticketWebOptionsApi)
    .then((groups) => {
      const levels = (groups as Record<string, WebOption[] | undefined>).slaLevels;
      return levels?.length ? levels : TICKET_SLA_LEVEL_OPTIONS;
    })
    .catch(() => TICKET_SLA_LEVEL_OPTIONS);
}

/** flow 流程实例（工单关联的审批流） */
export interface FlowInstanceResult {
  id?: number;
  code?: string;
  title?: string;
  templateId?: number;
  templateCode?: string;
  templateName?: string;
  flowableProcessInstanceId?: string;
  flowableDefId?: string;
  /** 实例状态：RUNNING / APPROVED / REJECTED / CANCELLED */
  status?: string;
  startTime?: string;
  endTime?: string;
  applicantId?: number;
  applicantName?: string;
  orgId?: number;
  orgName?: string;
  formData?: Record<string, unknown>;
  /** 审批任务流水 */
  tasks?: FlowTaskResult[];
}

/** flow 审批任务（办理记录） */
export interface FlowTaskResult {
  id?: number;
  instanceId?: number;
  /** 流程节点名称 */
  nodeName?: string;
  assigneePersonId?: number;
  assigneePersonName?: string;
  /** PENDING 待审批 / DONE 已办理 / CANCELLED 已取消 */
  status?: string;
  /** APPROVED 同意 / REJECTED 驳回 */
  action?: string;
  comment?: string;
  dealTime?: string;
  createTime?: string;
}

/** 审批流状态字典（与 flow Instance.Status 对齐） */
const TICKET_FLOW_STATUS_OPTIONS: WebOption[] = [
  { code: 'RUNNING', name: '审批中' },
  { code: 'APPROVED', name: '已通过' },
  { code: 'REJECTED', name: '已驳回' },
  { code: 'CANCELLED', name: '已撤销' },
];

export function getTicketFlowStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(TICKET_FLOW_STATUS_OPTIONS);
}

/** 提交结单/关单审批：发起 flow 流程实例 */
export async function submitTicketApprovalApi(
  id: number,
  params: { templateId?: number; formData?: Record<string, unknown> },
) {
  return requestClient.post<{ ticket: TicketDTO; instance: FlowInstanceResult }>(
    '/ticket/ticket/submit-approval',
    { id, ...params },
  );
}

/** 撤销审批：取消 flow 实例并恢复工单 */
export async function cancelTicketApprovalApi(id: number) {
  return requestClient.post<{ ticket: TicketDTO }>('/ticket/ticket/cancel-approval', { id });
}

/** 查询工单关联的流程实例进度（含审批任务流水） */
export async function getTicketFlowProgressApi(id: number) {
  return requestClient.post<FlowInstanceResult | null>('/ticket/ticket/flow-progress', { id });
}

/** 拉取 flow 最新状态并回写工单（LOCAL 模式无 MQ 时的手动同步入口） */
export async function syncTicketFlowStatusApi(id: number) {
  return requestClient.post<{ ticket: TicketDTO }>('/ticket/ticket/sync-flow-status', { id });
}

/** 认领：派到启用工作组后，组内成员认领并回填处理人 */
export async function claimTicketApi(id: number) {
  return requestClient.post<{ ticket: TicketDTO }>('/ticket/ticket/claim', { id });
}

/** 分派/转派参数：处理人与处理工作组至少指定一个 */
export interface TicketAssignParams {
  assigneePersonId?: number;
  assigneePersonName?: string;
  handleWorkGroupId?: number;
  handleWorkGroupName?: string;
}

/** 分派/转派 */
export async function assignTicketApi(id: number, params: TicketAssignParams) {
  return requestClient.post<{ ticket: TicketDTO }>('/ticket/ticket/assign', {
    id,
    ...params,
  });
}

/** 自动分派策略：LEAST_LOAD 最少未完结工单优先；ROUND_ROBIN 组内最久未被分派优先 */
export type TicketAutoAssignStrategy = 'LEAST_LOAD' | 'ROUND_ROBIN';

/** 自动分派策略下拉选项 */
export const TICKET_AUTO_ASSIGN_STRATEGY_OPTIONS: WebOption[] = [
  { code: 'LEAST_LOAD', name: '最少工单优先' },
  { code: 'ROUND_ROBIN', name: '轮询（最久未分派优先）' },
];

/** 自动分派参数：工作组不传时使用工单已有工作组 */
export interface TicketAutoAssignParams {
  handleWorkGroupId?: number;
  handleWorkGroupName?: string;
  strategy?: TicketAutoAssignStrategy;
}

/** 自动分派：按策略从工作组中选择处理人 */
export async function autoAssignTicketApi(id: number, params: TicketAutoAssignParams = {}) {
  return requestClient.post<{ ticket: TicketDTO }>('/ticket/ticket/auto-assign', {
    id,
    ...params,
  });
}
