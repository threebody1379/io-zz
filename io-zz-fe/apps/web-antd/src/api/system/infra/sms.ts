import type {
  BaseDTO,
  PageParams,
  PageResult,
  RateLimitRule,
  WebOption,
} from '../../common';

import { requestClient } from '#/api/request';

/**
 * 短信（SMS）模块接口
 * @description 对接 infra-server /sms/**（基础设施域，代理前缀 /api/infra）：
 * 本文件聚合三个子域——供应商（provider）/ 模板（template）/ 记录（msg）：
 * - 供应商：name 名称、code 唯一编码、type 类型（MOCK/ALIYUN）、config JSON 配置
 * - 模板：name 名称、code 唯一编码、type 类型（NOTIFY/MARKETING/VERIFY_CODE）、
 *   content 模板内容、status 状态（PENDING/ENABLED/DISABLED）、providers 供应商绑定、
 *   maxRetryCount 最大重试次数、limitRule 限流规则
 * - 记录：templateCode 模板编码、mobile 手机号、status 状态
 *   （PROCESSING/DELIVERED/FAILED/RECEIVED/UNRECEIVED）、sendTime/reportTime、
 *   contentParams 渲染参数、content 渲染内容、providerMeta 供应商快照、providerMsgId、
 *   failCount、bizType/bizNo/batchId
 * - upsert 为幂等新增/修改：带 id 即更新、不带即新增；审计字段由后端注入，前端不传
 */

/* ============================ 短信供应商（sms/provider） ============================ */

/** 供应商类型（与后端 SmsProviderType 枚举对应） */
export type SmsProviderType = 'MOCK' | 'ALIYUN';

/** 供应商配置（MOCK） */
export interface SmsProviderMockConfig {
  /** 模拟发送失败概率（0-100，为空时始终成功），用于演练降级/重试链路 */
  failRate?: number;
}

/** 供应商配置（ALIYUN）：全局凭据，签名与模板编码在模板 providers 上按模板配置 */
export interface SmsProviderAliyunConfig {
  /** AccessKey ID */
  accessKeyId?: string;
  /** AccessKey Secret（敏感字段，建议加密落库） */
  accessKeySecret?: string;
  /** 服务接入点（可选，默认 dysmsapi.aliyuncs.com） */
  endpoint?: string;
}

/** 短信供应商 DTO */
export interface SmsProviderDTO extends BaseDTO {
  /** 配置名称（展示用） */
  name?: string;
  /** 供应商编码（唯一键，模板 providers[].code 引用） */
  code?: string;
  /** 供应商类型（MOCK / ALIYUN），决定 Provider 实现类与 config 结构 */
  type?: SmsProviderType;
  /** 供应商配置（JSON，按 type 解析） */
  config?: Record<string, unknown>;
}

/** 供应商查询条件（分页） */
export interface SmsProviderPageQuery extends PageParams {
  /** 名称模糊匹配 */
  nameLike?: string;
  /** 供应商编码（精确） */
  code?: string;
  /** 供应商类型（精确） */
  type?: SmsProviderType;
}

/** 供应商列表查询条件（不分页） */
export interface SmsProviderListQuery {
  /** 供应商编码 */
  code?: string;
  /** 供应商类型 */
  type?: SmsProviderType;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改参数 */
export interface SmsProviderUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 配置名称 */
  name: string;
  /** 供应商编码（唯一） */
  code: string;
  /** 供应商类型（MOCK / ALIYUN） */
  type: SmsProviderType;
  /** 配置（按 type 解析） */
  config: Record<string, unknown>;
}

/** 内置类型选项（与后端 SmsProviderType 枚举对应，web-options 未提供 type 分组时使用） */
const SMS_PROVIDER_TYPE_OPTIONS: WebOption[] = [
  { code: 'MOCK', name: 'Mock 模拟' },
  { code: 'ALIYUN', name: '阿里云短信' },
];

/** 分页查询 */
export async function getSmsProviderPageApi(params: SmsProviderPageQuery) {
  return requestClient.post<PageResult<SmsProviderDTO>>('/infra/sms/provider/page', params);
}

/** 列表（不分页） */
export async function getSmsProviderListApi(params?: SmsProviderListQuery) {
  return requestClient.post<SmsProviderDTO[]>('/infra/sms/provider/list', params ?? {});
}

/** 详情 */
export async function getSmsProviderDetailApi(id: number) {
  return requestClient.post<SmsProviderDTO>('/infra/sms/provider/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertSmsProviderApi(params: SmsProviderUpsertParams) {
  return requestClient.post<{ provider: SmsProviderDTO }>('/infra/sms/provider/upsert', params);
}

/** 供应商类型下拉选项（内置兜底，web-options 未提供 type 分组） */
export function getSmsProviderTypeOptions(): Promise<WebOption[]> {
  return Promise.resolve(SMS_PROVIDER_TYPE_OPTIONS);
}

/* ============================ 短信模板（sms/template） ============================ */

/** 模板类型（与后端 SmsTemplate.SmsType 对应） */
export type SmsTemplateType = 'MARKETING' | 'NOTIFY' | 'VERIFY_CODE';

/** 模板状态（与后端 SmsTemplate.Status 对应） */
export type SmsTemplateStatus = 'DISABLED' | 'ENABLED' | 'PENDING';

/** 模板绑定的供应商元信息 */
export interface SmsProviderMeta {
  /** 供应商编码（引用 sms_provider.code） */
  code: string;
  /** 供应商名称（冗余，便于展示） */
  name?: string;
  /** 供应商侧的模板编码 */
  msgCode?: string;
  /** 供应商侧的短信签名（如阿里云签名；模板化供应商按需配置） */
  signName?: string;
  /** 优先级（数值越小优先级越高） */
  priority?: number;
}

/** 短信模板 DTO */
export interface SmsTemplateDTO extends BaseDTO {
  /** 模板名称 */
  name?: string;
  /** 模板编码（唯一键） */
  code?: string;
  /** 模板类型 */
  type?: SmsTemplateType;
  /** 模板内容（变量占位符按业务约定，如 ${xxx}） */
  content?: string;
  /** 状态 */
  status?: SmsTemplateStatus;
  /** 绑定的短信供应商列表 */
  providers?: SmsProviderMeta[];
  /** 最大重试次数 */
  maxRetryCount?: number;
  /** 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位） */
  limitRule?: RateLimitRule;
  /** 模板绑定的短信供应商（code -> provider，needProvider = true 时返回） */
  providerMap?: Record<string, { code?: string; name?: string }>;
}

/** 模板查询条件（分页） */
export interface SmsTemplatePageQuery extends PageParams {
  /** 名称模糊匹配 */
  nameLike?: string;
  /** 模板编码（精确） */
  code?: string;
  /** 状态（精确） */
  status?: SmsTemplateStatus;
  /** 类型（精确） */
  type?: SmsTemplateType;
  /** 是否回填关联供应商（返回 providerMap 字段） */
  needProvider?: boolean;
}

/** 模板列表查询条件（不分页） */
export interface SmsTemplateListQuery {
  /** 模板编码 */
  code?: string;
  /** 状态 */
  status?: SmsTemplateStatus;
  /** 类型 */
  type?: SmsTemplateType;
  /** 是否回填关联供应商 */
  needProvider?: boolean;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改参数 */
export interface SmsTemplateUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 模板名称 */
  name: string;
  /** 模板编码（唯一） */
  code: string;
  /** 模板类型 */
  type: SmsTemplateType;
  /** 模板内容 */
  content?: string;
  /** 状态 */
  status: SmsTemplateStatus;
  /** 绑定的短信供应商列表 */
  providers?: SmsProviderMeta[];
  /** 最大重试次数 */
  maxRetryCount?: number;
  /** 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位） */
  limitRule?: RateLimitRule;
}

/** 内置类型选项（web-options 返回同名枚举，中文文案前端映射） */
const SMS_TEMPLATE_TYPE_OPTIONS: WebOption[] = [
  { code: 'NOTIFY', name: '通知类' },
  { code: 'MARKETING', name: '营销类' },
  { code: 'VERIFY_CODE', name: '验证码' },
];

/** 内置状态选项（web-options 返回同名枚举，中文文案前端映射） */
const SMS_TEMPLATE_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待启用' },
  { code: 'ENABLED', name: '已启用' },
  { code: 'DISABLED', name: '已停用' },
];

/** 分页查询（needProvider=true 回填供应商信息） */
export async function getSmsTemplatePageApi(params: SmsTemplatePageQuery) {
  return requestClient.post<PageResult<SmsTemplateDTO>>('/infra/sms/template/page', {
    ...params,
    needProvider: true,
  });
}

/** 列表（不分页） */
export async function getSmsTemplateListApi(params?: SmsTemplateListQuery) {
  return requestClient.post<SmsTemplateDTO[]>('/infra/sms/template/list', params ?? {});
}

/** 详情（needProvider=true 回填供应商信息） */
export async function getSmsTemplateDetailApi(id: number) {
  return requestClient.post<SmsTemplateDTO>('/infra/sms/template/detail', {
    id,
    needProvider: true,
  });
}

/** 新增/修改（幂等 upsert） */
export async function upsertSmsTemplateApi(params: SmsTemplateUpsertParams) {
  return requestClient.post<{ template: SmsTemplateDTO }>('/infra/sms/template/upsert', params);
}

/** 模板类型下拉选项（内置兜底，web-options 返回同名英文枚举） */
export function getSmsTemplateTypeOptions(): Promise<WebOption[]> {
  return Promise.resolve(SMS_TEMPLATE_TYPE_OPTIONS);
}

/** 模板状态下拉选项（内置兜底） */
export function getSmsTemplateStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(SMS_TEMPLATE_STATUS_OPTIONS);
}

/** 短信发送（同步 / 异步共用）请求参数 */
export interface SmsSendReq {
  /** 模板编码（关联模板） */
  code: string;
  /** 接收手机号列表（1-100 个） */
  mobiles: string[];
  /** 模板变量（占位符 -> 值） */
  params?: Record<string, unknown>;
  /** 业务类型（可选） */
  bizType?: string;
  /** 业务单号（可选） */
  bizNo?: string;
}

/**
 * 短信同步发送（业务发送 / 模板测试），对接 /sms/sync-send
 * @description 同步发送：接口返回前完成短信发送流程，可即时得到发送结果
 */
export async function sendSmsSyncApi(params: SmsSendReq) {
  return requestClient.post('/infra/sms/sync-send', params);
}

/**
 * 短信异步发送（业务发送），对接 /sms/async-send
 * @description 异步发送：接口仅受理，发送流程在后台异步执行（结果见短信记录）
 */
export async function sendSmsAsyncApi(params: SmsSendReq) {
  return requestClient.post('/infra/sms/async-send', params);
}

/* ============================ 短信记录（sms/msg） ============================ */

/** 发送状态（与后端 SmsMsg.Status 对应） */
export type SmsMsgStatus =
  | 'DELIVERED'
  | 'FAILED'
  | 'PROCESSING'
  | 'RECEIVED'
  | 'UNRECEIVED';

/** 供应商快照（与 SmsTemplate.ProviderMeta 同构，冗余到消息） */
export interface SmsMsgProviderMeta {
  code?: string;
  name?: string;
  /** 供应商侧的模板编码 */
  msgCode?: string;
  /** 优先级 */
  priority?: number;
}

/** 短信记录 DTO */
export interface SmsMsgDTO extends BaseDTO {
  /** 关联模板 ID */
  templateId?: number;
  /** 关联模板编码 */
  templateCode?: string;
  /** 接收手机号 */
  mobile?: string;
  /** 发送状态 */
  status?: SmsMsgStatus;
  /** 提交到供应商时间 */
  sendTime?: string;
  /** 供应商回执时间 */
  reportTime?: string;
  /** 渲染短信内容时的业务参数 */
  contentParams?: Record<string, unknown>;
  /** 最终渲染后的短信内容 */
  content?: string;
  /** 业务类型 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 批量发送批次 ID */
  batchId?: number;
  /** 当前发送的供应商信息快照 */
  providerMeta?: SmsMsgProviderMeta;
  /** 供应商侧消息 ID */
  providerMsgId?: string;
  /** 已失败重试次数 */
  failCount?: number;
  /** 关联的短信模板（needTemplate = true 时返回） */
  template?: { code?: string; id?: number; name?: string; type?: string };
}

/** 记录查询条件（分页） */
export interface SmsMsgPageQuery extends PageParams {
  /** 模板编码 */
  templateCode?: string;
  /** 接收手机号（模糊/精确按后端实现） */
  mobile?: string;
  /** 发送状态 */
  status?: SmsMsgStatus;
  /** 业务类型 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 批次 ID */
  batchId?: number;
  /** 是否回填关联模板（返回 template 字段） */
  needTemplate?: boolean;
}

/** 内置状态选项（web-options 返回同名枚举，中文文案前端映射） */
const SMS_MSG_STATUS_OPTIONS: WebOption[] = [
  { code: 'PROCESSING', name: '处理中' },
  { code: 'DELIVERED', name: '已下发' },
  { code: 'FAILED', name: '发送失败' },
  { code: 'RECEIVED', name: '已送达' },
  { code: 'UNRECEIVED', name: '未收到' },
];

/** 分页查询（needTemplate=true 回填模板信息） */
export async function getSmsMsgPageApi(params: SmsMsgPageQuery) {
  return requestClient.post<PageResult<SmsMsgDTO>>('/infra/sms/msg/page', {
    ...params,
    needTemplate: true,
  });
}

/** 详情（needTemplate=true 回填模板信息） */
export async function getSmsMsgDetailApi(id: number) {
  return requestClient.post<SmsMsgDTO>('/infra/sms/msg/detail', {
    id,
    needTemplate: true,
  });
}

/** 记录状态下拉选项（内置兜底） */
export function getSmsMsgStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(SMS_MSG_STATUS_OPTIONS);
}

/** 批量重发请求参数 */
export interface SmsMsgBatchSendReq {
  /** 短信记录 ID 列表 */
  ids: number[];
}

/**
 * 批量重发（处理中 / 失败记录可重新发送），对接 /sms/msg/batch-send
 * @description operator 由后端统一注入（项目约定前端严禁传 WebOperator），前端仅传记录 ID 列表
 */
export async function batchSendSmsMsgApi(params: SmsMsgBatchSendReq) {
  return requestClient.post('/infra/sms/msg/batch-send', params);
}
