import type {
  BaseDTO,
  PageParams,
  PageResult,
  RateLimitRule,
  WebOption,
} from '../../common';

import { requestClient } from '#/api/request';

/**
 * 邮件（Email）模块接口
 * @description 对接 infra-server /email/**（基础设施域，代理前缀 /api/infra）：
 * 本文件聚合四个子域——发送（sync-send）/ 供应商（provider）/ 规则（rule）/ 日志（log）：
 * - /email/sync-send 同步发送：按规则编码 code 匹配 sys_email_rule，收件人/主题缺省时取规则默认；
 *   发送结果以邮件发送日志（EmailLog）为准，HTTP 成功仅代表入队完成
 * - 供应商：name 展示名、code 唯一编码、bean 实现（如 defaultProvider）、config JSON 配置（SMTP）
 * - 规则：name/code/defaultSubject/providerCode/defaultRecipients/contentBuilder/templateContent/
 *   priority/status/limitRule；providerCode 关联 email_provider.code
 * - 日志：由发送链路自动落库，status（PENDING/SENDING/SENT/FAILED）、feature 位掩码、
 *   rule 关联规则（needRule=true 回填）
 * - upsert 为幂等新增/修改：带 id 即更新、不带即新增；审计字段由后端注入，前端不传
 */

/* ============================ 邮件发送（email/sync-send） ============================ */

/**
 * 邮件发送（EmailController）模块接口
 * @description 对接 infra-server /email/**（基础设施域，代理前缀 /api/infra）：
 * - /email/sync-send 同步发送：按规则编码 code 匹配 sys_email_rule，
 *   收件人/主题缺省时取规则配置的默认值（defaultRecipients / defaultSubject），
 *   模板渲染参数缺省仅注入 _timestamp 通用参数
 * - 发送结果以邮件发送日志（EmailLog）为准，HTTP 成功仅代表入队完成
 */

/** 同步发送入参 */
export interface EmailSyncSendParams {
  /** 规则编码（对应 email_rule.code，必填） */
  code: string;
  /** 收件人（逗号分隔多个邮箱）；为空时使用规则默认收件人 */
  recipients?: string;
  /** 主题；为空时使用规则默认主题 */
  subject?: string;
  /** 模板渲染参数（如规则模板含占位符时使用） */
  params?: Record<string, unknown>;
}

/** 同步发送邮件（阻塞到发送完成，规则/收件人/供应商异常将直接抛错） */
export async function syncSendEmailApi(params: EmailSyncSendParams) {
  const { code, recipients, subject, params: renderParams } = params;
  return requestClient.post<void>('/infra/email/sync-send', {
    code,
    // 收件人仅当显式填写时传参，未填写交由后端取规则默认收件人
    ...(recipients?.trim()
      ? {
          recipients: recipients
            .split(',')
            .map((item) => item.trim())
            .filter(Boolean),
        }
      : {}),
    ...(subject?.trim() ? { subject: subject.trim() } : {}),
    ...(renderParams && Object.keys(renderParams).length ? { params: renderParams } : {}),
  });
}

/* ============================ 邮件供应商（email/provider） ============================ */

/**
 * 邮件供应商（EmailProvider）模块接口
 * @description 对接 infra-server /email/provider/**（基础设施域，代理前缀 /api/infra）：
 * - 供应商配置：name 展示名、code 唯一编码、bean 实现（如 defaultProvider）、
 *   config 为 JSON 配置（按 bean 解析）
 * - 当前 bean=defaultProvider 即 SMTP 实现，config 结构见 EmailProviderConfig
 * - 与 OSS 不同：无启用/禁用 status 字段；Feature 位掩码枚举当前为空
 * - config.password 为敏感字段：编辑时留空表示保持不变（前端回填原值，避免被整体覆盖清空）
 */

/** web-options 路径 */
const EMAIL_PROVIDER_OPTIONS_PATH = '/infra/email/provider/web-options';

/** 供应商配置（SMTP / defaultProvider） */
export interface EmailProviderConfig {
  /** SMTP 主机 */
  host?: string;
  /** SMTP 端口（默认 25） */
  port?: number;
  /** 用户名 */
  username?: string;
  /** 密码（敏感字段，编辑留空表示不修改） */
  password?: string;
  /** 发件人显示名（From） */
  displayName?: string;
  /** 额外 JavaMail 属性（键值对） */
  properties?: Record<string, string>;
}

/** 邮件供应商 DTO */
export interface EmailProviderDTO extends BaseDTO {
  /** 配置名称（展示用） */
  name?: string;
  /** 供应商编码（唯一键，邮件规则引用） */
  code?: string;
  /** 实现 Provider 接口的 Spring Bean 名称（如 defaultProvider） */
  bean?: string;
  /** 供应商配置（JSON，按 bean 解析；defaultProvider → SMTP 配置） */
  config?: Record<string, unknown>;
  /** 特性位掩码（Feature 枚举当前为空） */
  feature?: number;
}

/** 供应商查询条件（分页） */
export interface EmailProviderPageQuery extends PageParams {
  /** 名称模糊匹配 */
  nameLike?: string;
  /** 供应商编码（精确） */
  code?: string;
  /** 实现 Bean 名称（精确） */
  bean?: string;
}

/** 供应商列表查询条件（不分页） */
export interface EmailProviderListQuery {
  /** 供应商编码 */
  code?: string;
  /** 实现 Bean 名称 */
  bean?: string;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改参数 */
export interface EmailProviderUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 配置名称 */
  name: string;
  /** 供应商编码（唯一） */
  code: string;
  /** 实现 Bean 名称 */
  bean: string;
  /** 配置（按 bean 解析） */
  config: Record<string, unknown>;
}

/** 内置 Bean 选项（web-options 未提供 beans 分组，使用内置兜底） */
const EMAIL_PROVIDER_BEAN_OPTIONS: WebOption[] = [
  { code: 'defaultProvider', name: '默认（SMTP）' },
];

/** 供应商字典（web-options）：当前仅含空的 features 分组 */
export async function emailProviderWebOptionsApi() {
  return requestClient.post<{ features: WebOption[] }>(EMAIL_PROVIDER_OPTIONS_PATH);
}

/** 分页查询 */
export async function getEmailProviderPageApi(params: EmailProviderPageQuery) {
  return requestClient.post<PageResult<EmailProviderDTO>>(
    '/infra/email/provider/page',
    params,
  );
}

/** 列表（不分页） */
export async function getEmailProviderListApi(params?: EmailProviderListQuery) {
  return requestClient.post<EmailProviderDTO[]>(
    '/infra/email/provider/list',
    params ?? {},
  );
}

/** 详情 */
export async function getEmailProviderDetailApi(id: number) {
  return requestClient.post<EmailProviderDTO>('/infra/email/provider/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertEmailProviderApi(params: EmailProviderUpsertParams) {
  return requestClient.post<{ provider: EmailProviderDTO }>(
    '/infra/email/provider/upsert',
    params,
  );
}

/** 供应商 Bean 下拉选项（内置兜底，web-options 未提供 beans 分组） */
export function getEmailProviderBeanOptions(): Promise<WebOption[]> {
  return Promise.resolve(EMAIL_PROVIDER_BEAN_OPTIONS);
}

/* ============================ 邮件规则（email/rule） ============================ */

/**
 * 邮件规则（EmailRule）模块接口
 * @description 对接 infra-server /email/rule/**（基础设施域，代理前缀 /api/infra）：
 * - 规则配置：name 名称、code 唯一编码、defaultSubject 默认主题、providerCode 关联供应商编码、
 *   defaultRecipients 默认收件人、contentBuilder 内容构建器、templateContent 模板、priority 优先级
 * - status 状态（PENDING/ENABLED/DISABLED）、limitRule 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位）
 * - Feature 位掩码：DISCARD_EVENT_PARAM（发送事件时不携带业务参数）
 * - providerCode 关联 email_provider.code；列表/详情可通过 needProvider 获取供应商名称
 */

/** web-options 路径 */
const EMAIL_RULE_OPTIONS_PATH = '/infra/email/rule/web-options';

/** 邮件规则状态（与后端 EmailRule.Status 对应） */
export type EmailRuleStatus = 'DISABLED' | 'ENABLED' | 'PENDING';

/** 内置状态选项（web-options 返回同名枚举，中文文案前端映射） */
export const EMAIL_RULE_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待启用' },
  { code: 'ENABLED', name: '已启用' },
  { code: 'DISABLED', name: '已停用' },
];

/** 邮件规则状态下拉选项（内置兜底） */
export function getEmailRuleStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(EMAIL_RULE_STATUS_OPTIONS);
}

/** 内容构建器选项（web-options 未提供分组，使用内置兜底） */
export const EMAIL_RULE_CONTENT_BUILDER_OPTIONS: WebOption[] = [
  { code: 'simpleBuilder', name: '简单文本' },
  { code: 'freemarkerBuilder', name: 'Freemarker 模板' },
];

/** 邮件规则 DTO */
export interface EmailRuleDTO extends BaseDTO {
  /** 规则名称（展示用） */
  name?: string;
  /** 规则编码（唯一键；调用方入参 emailParam.code 对应此字段） */
  code?: string;
  /** 默认主题（调用方未传 subject 时使用） */
  defaultSubject?: string;
  /** 使用的邮件供应商编码（对应 email_provider.code） */
  providerCode?: string;
  /** 默认收件人（逗号分隔邮箱；调用方未传 recipients 时使用） */
  defaultRecipients?: string;
  /** 内容构建 Bean 名称：simpleBuilder / freemarkerBuilder */
  contentBuilder?: string;
  /** 模板内容（freemarker / 纯文本模板，具体语义由 contentBuilder 决定） */
  templateContent?: string;
  /** 优先级（数值越小优先级越高） */
  priority?: number;
  /** 状态 */
  status?: EmailRuleStatus;
  /** 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位） */
  limitRule?: RateLimitRule;
  /** 特性位掩码 */
  feature?: number;
  /** 关联启用的特性（Feature 名，派生字段） */
  features?: string[];
  /** 关联的邮件供应商（needProvider = true 时返回） */
  provider?: EmailProviderDTO;
}

/** 规则查询条件（分页） */
export interface EmailRulePageQuery extends PageParams {
  /** 名称模糊匹配 */
  nameLike?: string;
  /** 规则编码（精确） */
  code?: string;
  /** 供应商编码（精确） */
  providerCode?: string;
  /** 内容构建器（精确） */
  contentBuilder?: string;
  /** 状态（精确） */
  status?: EmailRuleStatus;
}

/** 规则列表查询条件（不分页） */
export interface EmailRuleListQuery {
  /** 规则编码 */
  code?: string;
  /** 供应商编码 */
  providerCode?: string;
  /** 是否回填关联供应商（返回 provider 字段） */
  needProvider?: boolean;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改参数 */
export interface EmailRuleUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 规则名称 */
  name: string;
  /** 规则编码（唯一） */
  code: string;
  /** 默认主题 */
  defaultSubject?: string;
  /** 供应商编码（关联 email_provider.code） */
  providerCode: string;
  /** 默认收件人（逗号分隔） */
  defaultRecipients?: string;
  /** 内容构建器 */
  contentBuilder?: string;
  /** 模板内容 */
  templateContent?: string;
  /** 优先级（数值越小优先级越高） */
  priority?: number;
  /** 状态 */
  status?: EmailRuleStatus;
  /** 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位） */
  limitRule?: RateLimitRule;
  /** 启用的特性（Feature 名） */
  enabledFeatures?: string[];
  /** 禁用的特性（Feature 名） */
  disabledFeatures?: string[];
}

/** 邮件规则字典（web-options）：返回 features 分组 */
async function emailRuleWebOptionsApi() {
  return requestClient.post<{ features: WebOption[] }>(EMAIL_RULE_OPTIONS_PATH);
}

/** 分页查询（needProvider=true 回填供应商名称） */
export async function getEmailRulePageApi(params: EmailRulePageQuery) {
  return requestClient.post<PageResult<EmailRuleDTO>>('/infra/email/rule/page', {
    ...params,
    needProvider: true,
  });
}

/** 列表（不分页） */
export async function getEmailRuleListApi(params?: EmailRuleListQuery) {
  return requestClient.post<EmailRuleDTO[]>('/infra/email/rule/list', params ?? {});
}

/** 详情 */
export async function getEmailRuleDetailApi(id: number) {
  return requestClient.post<EmailRuleDTO>('/infra/email/rule/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertEmailRuleApi(params: EmailRuleUpsertParams) {
  return requestClient.post<{ rule: EmailRuleDTO }>('/infra/email/rule/upsert', params);
}

/** 规则特性下拉选项（web-options 的 features 分组） */
export async function getEmailRuleFeatureOptions(): Promise<WebOption[]> {
  const res = await emailRuleWebOptionsApi();
  return res.features ?? [];
}

/** 内容构建器下拉选项（内置兜底，web-options 未提供分组） */
export function getEmailRuleContentBuilderOptions(): Promise<WebOption[]> {
  return Promise.resolve(EMAIL_RULE_CONTENT_BUILDER_OPTIONS);
}

/* ============================ 邮件日志（email/log） ============================ */

/**
 * 邮件日志（EmailLog）模块接口
 * @description 对接 infra-server /email/log/**（基础设施域，代理前缀 /api/infra）：
 * - 日志由发送链路自动落库：ruleId/ruleCode 冗余关联规则、subject 主题、recipients 收件人、
 *   ccMails 抄送、content 渲染后正文、params 业务参数、attachments 附件（base64）、
 *   status 发送状态、bizType 业务类型、bizNo 业务单号
 * - 状态 Status：PENDING 待发送 / SENDING 发送中 / SENT 已发送 / FAILED 发送失败
 * - Feature 位掩码：NEED_RETRY（需要重试）/ SYNC（同步发送）/ ASYNC（异步发送）
 * - 列表/详情可通过 needRule = true 回填关联规则名称（rule 字段）
 */

/** 邮件日志发送状态（枚举名，展示文案以 web-options statuses 为准） */
export type EmailLogStatus = 'FAILED' | 'PENDING' | 'SENDING' | 'SENT';

/** 邮件附件 */
export interface EmailLogAttachment {
  /** 附件文件名 */
  fileName?: string;
  /** 附件内容（base64） */
  content?: string;
}

/** 邮件日志 DTO */
export interface EmailLogDTO extends BaseDTO {
  /** 关联的规则 ID（冗余，便于追溯） */
  ruleId?: number;
  /** 关联的规则编码（冗余，便于追溯） */
  ruleCode?: string;
  /** 邮件主题 */
  subject?: string;
  /** 收件人列表（逗号分隔明文邮箱） */
  recipients?: string;
  /** 抄送人列表（逗号分隔明文邮箱） */
  ccMails?: string;
  /** 渲染后的邮件正文（HTML 或 TEXT） */
  content?: string;
  /** 业务参数 */
  params?: null | Record<string, unknown>;
  /** 附件列表 */
  attachments?: EmailLogAttachment[];
  /** 发送状态 */
  status?: EmailLogStatus;
  /** 业务类型 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 特性位掩码 */
  feature?: number;
  /** 关联启用的特性（Feature 名，派生字段） */
  features?: string[];
  /** 关联的邮件规则（needRule = true 时返回） */
  rule?: EmailRuleDTO;
}

/** 日志查询条件（分页） */
export interface EmailLogPageQuery extends PageParams {
  /** 规则 ID（精确） */
  ruleId?: number;
  /** 规则编码（精确） */
  ruleCode?: string;
  /** 发送状态（精确） */
  status?: EmailLogStatus;
  /** 业务类型（精确） */
  bizType?: string;
  /** 业务单号（精确） */
  bizNo?: string;
  /** 排序，如 ['id__DESC'] */
  sort?: string[];
}

/** 日志列表查询条件（不分页） */
export interface EmailLogListQuery {
  /** 日志 ID */
  id?: number;
  /** 规则 ID */
  ruleId?: number;
  /** 规则编码 */
  ruleCode?: string;
  /** 发送状态 */
  status?: EmailLogStatus;
  /** 业务类型 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 是否回填关联规则（返回 rule 字段） */
  needRule?: boolean;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改参数（由发送链路落库；管理端一般只读） */
export interface EmailLogUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 关联的规则 ID */
  ruleId?: number;
  /** 关联的规则编码 */
  ruleCode?: string;
  /** 发送状态 */
  status?: EmailLogStatus;
  /** 邮件主题 */
  subject?: string;
  /** 收件人列表（逗号分隔） */
  recipients?: string;
  /** 抄送人列表（逗号分隔） */
  ccMails?: string;
  /** 渲染后的邮件正文 */
  content?: string;
  /** 业务参数 */
  params?: Record<string, unknown>;
  /** 附件列表（fileName + base64 content） */
  attachments?: EmailLogAttachment[];
  /** 业务类型 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 启用的特性（Feature 名） */
  enabledFeatures?: string[];
  /** 禁用的特性（Feature 名） */
  disabledFeatures?: string[];
}

/** 邮件日志字典（web-options）：返回 statuses、features 分组 */
async function emailLogWebOptionsApi() {
  return requestClient.post<{ features: WebOption[]; statuses: WebOption[] }>(
    '/infra/email/log/web-options',
  );
}

/** 分页查询（needRule=true 回填关联规则名称） */
export async function getEmailLogPageApi(params: EmailLogPageQuery) {
  return requestClient.post<PageResult<EmailLogDTO>>('/infra/email/log/page', {
    ...params,
    needRule: true,
  });
}

/** 列表（不分页） */
export async function getEmailLogListApi(params?: EmailLogListQuery) {
  return requestClient.post<EmailLogDTO[]>(
    '/infra/email/log/list',
    params ?? {},
  );
}

/** 详情（needRule=true 回填关联规则名称） */
export async function getEmailLogDetailApi(id: number) {
  return requestClient.post<EmailLogDTO>('/infra/email/log/detail', {
    id,
    needRule: true,
  });
}

/** 新增/修改（幂等 upsert） */
export async function upsertEmailLogApi(params: EmailLogUpsertParams) {
  return requestClient.post<{ log: EmailLogDTO }>(
    '/infra/email/log/upsert',
    params,
  );
}

/** 日志状态下拉选项（web-options 的 statuses 分组） */
export async function getEmailLogStatusOptions(): Promise<WebOption[]> {
  const res = await emailLogWebOptionsApi();
  return res.statuses ?? [];
}

/** 日志特性下拉选项（web-options 的 features 分组） */
export async function getEmailLogFeatureOptions(): Promise<WebOption[]> {
  const res = await emailLogWebOptionsApi();
  return res.features ?? [];
}
