import type {
  BaseDTO,
  PageParams,
  PageResult,
  RateLimitRule,
  WebOption,
} from '../../common';

import { getEmailRuleListApi } from './email';
import { getSmsTemplateListApi } from './sms';
import { requestClient } from '#/api/request';

/**
 * 验证码（Captcha）模块接口
 * @description 对接 infra-server /captcha/**（基础设施域，代理前缀 /api/infra）：
 * 本文件聚合两个子域——规则（rule）/ 记录（captcha）：
 * - 规则：code 规则编码、type 发送类型（SMS 短信 / EMAIL 邮件）、templateCode 使用的模板编码、
 *   limitRule 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位）、
 *   digit 验证码位数、expireSeconds 验证码有效秒数、status 状态（ENABLE/DISABLE）
 * - 记录：由验证码发送链路自动落库，ruleCode 关联规则编码、recipient 接收方（手机号 / 邮箱）、
 *   status 状态（PENDING 待验证 / USED 已使用 / EXPIRED 已过期）、code 验证码内容、expireTime 过期时间
 * - 发送 /captcha/send 按 ruleCode 匹配规则（发送类型、模板、位数、有效秒数由规则配置），
 *   发送到 recipient（SMS 规则填手机号、EMAIL 规则填邮箱）
 * - upsert / 查询的 operator、审计字段（creator/modifier 等）由后端统一注入与返回，前端不传
 */

/* ============================ 验证码规则（captcha/rule） ============================ */

/**
 * 验证码规则（CaptchaRule）模块接口
 * @description 对接 infra-server /captcha/rule/**（基础设施域，代理前缀 /api/infra）：
 * - 规则配置：code 规则编码、type 发送类型（SMS 短信 / EMAIL 邮件）、
 *   templateCode 使用的模板编码（SMS 引用短信模板 code、EMAIL 引用邮件规则 code，
 *   表单下拉选项按 type 动态加载对应列表）、limitRule 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位）、
 *   digit 验证码位数、expireSeconds 验证码有效秒数、status 状态（ENABLE/DISABLE）
 * - upsert/查询的 operator、审计字段（creator/modifier 等）由后端统一注入与返回，前端不传
 */

/** 验证码发送类型（与后端 CaptchaRule.Type 对应） */
export type CaptchaRuleType = 'EMAIL' | 'SMS';

/** 验证码规则状态（与后端 CaptchaRule.Status 对应） */
export type CaptchaRuleStatus = 'DISABLE' | 'ENABLE';

/** 验证码规则 DTO */
export interface CaptchaRuleDTO extends BaseDTO {
  /** 规则编码（唯一键，业务调用侧通过编码引用规则） */
  code?: string;
  /** 发送类型 */
  type?: CaptchaRuleType;
  /** 使用的短信 / 邮件模板编码 */
  templateCode?: string;
  /** 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位） */
  limitRule?: RateLimitRule;
  /** 验证码位数 */
  digit?: number;
  /** 验证码有效秒数 */
  expireSeconds?: number;
  /** 状态 */
  status?: CaptchaRuleStatus;
}

/** 规则查询条件（分页） */
export interface CaptchaRulePageQuery extends PageParams {
  /** 规则编码（精确） */
  code?: string;
  /** 发送类型（精确） */
  type?: CaptchaRuleType;
  /** 状态（精确） */
  status?: CaptchaRuleStatus;
}

/** 新增 / 修改参数 */
export interface CaptchaRuleUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 规则编码（唯一） */
  code: string;
  /** 发送类型 */
  type: CaptchaRuleType;
  /** 使用的短信 / 邮件模板编码 */
  templateCode?: string;
  /** 限流规则（RateLimitRule：permit 允许次数 / interval 间隔 / timeUnit 单位） */
  limitRule?: RateLimitRule;
  /** 验证码位数 */
  digit?: number;
  /** 验证码有效秒数 */
  expireSeconds?: number;
  /** 状态 */
  status?: CaptchaRuleStatus;
}

/** 内置发送类型选项（web-options 未提供分组时兜底） */
const CAPTCHA_RULE_TYPE_OPTIONS: WebOption[] = [
  { code: 'SMS', name: '短信' },
  { code: 'EMAIL', name: '邮件' },
];

/** 内置状态选项（web-options 返回同名枚举，中文文案前端映射） */
const CAPTCHA_RULE_STATUS_OPTIONS: WebOption[] = [
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
];

/** 验证码规则状态下拉选项（内置兜底） */
export function getCaptchaRuleStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(CAPTCHA_RULE_STATUS_OPTIONS);
}

/** 分页查询 */
export async function getCaptchaRulePageApi(params: CaptchaRulePageQuery) {
  return requestClient.post<PageResult<CaptchaRuleDTO>>('/infra/captcha/rule/page', params);
}

/** 详情 */
export async function getCaptchaRuleDetailApi(id: number) {
  return requestClient.post<CaptchaRuleDTO>('/infra/captcha/rule/detail', { id });
}

/** 新增 / 修改（幂等 upsert） */
export async function upsertCaptchaRuleApi(params: CaptchaRuleUpsertParams) {
  return requestClient.post<{ rule: CaptchaRuleDTO }>('/infra/captcha/rule/upsert', params);
}

/** 发送类型下拉选项（内置兜底） */
export function getCaptchaRuleTypeOptions(): Promise<WebOption[]> {
  return Promise.resolve(CAPTCHA_RULE_TYPE_OPTIONS);
}

/**
 * 按发送类型加载对应模板下拉选项
 * @description 短信类型查询短信模板（SmsTemplate），邮件类型查询邮件规则（EmailRule，
 * 邮件模板内容在规则内维护，发送按规则编码匹配）；返回 code → name 供表单下拉选择，
 * 同时允许用户手动输入列表之外的任意编码
 */
export async function getCaptchaRuleTemplateOptions(
  type?: CaptchaRuleType,
): Promise<WebOption[]> {
  if (type !== 'SMS' && type !== 'EMAIL') {
    return [];
  }
  const templateList =
    type === 'SMS'
      ? await getSmsTemplateListApi({ limitSize: 200 })
      : await getEmailRuleListApi({ limitSize: 200 });
  return (templateList ?? [])
    .map((item) => ({ code: item.code ?? '', name: item.name ?? item.code ?? '' }))
    .filter((item) => Boolean(item.code));
}

/* ============================ 验证码记录（captcha） ============================ */

/**
 * 验证码记录（Captcha）模块接口
 * @description 对接 infra-server /captcha/**（基础设施域，代理前缀 /api/infra）：
 * - 发送 /captcha/send：按规则编码 ruleCode 匹配验证码规则（发送类型、模板、位数、有效秒数由规则配置），
 *   发送到接收方 recipient（SMS 规则填手机号、EMAIL 规则填邮箱）
 * - 记录由验证码发送链路自动落库：ruleCode 关联规则编码、recipient 接收方（手机号 / 邮箱）、
 *   status 状态（PENDING 待验证 / USED 已使用 / EXPIRED 已过期）、code 验证码内容、expireTime 过期时间
 * - 列表 / 详情可传 needRule = true 回填关联规则（rule 字段）
 */

/** 验证码状态（与后端 Captcha.Status 对应） */
export type CaptchaStatus = 'EXPIRED' | 'PENDING' | 'USED';

/** 验证码记录 DTO */
export interface CaptchaDTO extends BaseDTO {
  /** 关联的规则编码（冗余，便于追溯） */
  ruleCode?: string;
  /** 接收方（手机号或邮箱） */
  recipient?: string;
  /** 状态：PENDING 待验证 / USED 已使用 / EXPIRED 已过期 */
  status?: CaptchaStatus;
  /** 验证码内容 */
  code?: string;
  /** 过期时间 */
  expireTime?: string;
  /** 关联的验证码规则（needRule = true 时返回） */
  rule?: CaptchaRuleDTO;
}

/** 记录查询条件（分页） */
export interface CaptchaPageQuery extends PageParams {
  /** 规则编码（精确） */
  ruleCode?: string;
  /** 接收方（手机号 / 邮箱，模糊匹配） */
  recipient?: string;
  /** 状态（精确） */
  status?: CaptchaStatus;
}

/** 内置状态选项（web-options 未提供分组时兜底） */
const CAPTCHA_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待验证' },
  { code: 'USED', name: '已使用' },
  { code: 'EXPIRED', name: '已过期' },
];

/** 发送验证码入参 */
export interface CaptchaSendParams {
  /** 规则编码（对应 captcha_rule.code，发送类型 / 模板等由规则配置） */
  ruleCode: string;
  /** 接收方（短信规则填手机号、邮件规则填邮箱） */
  recipient: string;
}

/** 发送验证码（测试 / 业务通用），对接 /captcha/send */
export async function sendCaptchaApi(params: CaptchaSendParams) {
  return requestClient.post('/infra/captcha/send', params);
}

/** 分页查询（needRule=true 回填关联规则） */
export async function getCaptchaPageApi(params: CaptchaPageQuery) {
  return requestClient.post<PageResult<CaptchaDTO>>('/infra/captcha/page', {
    ...params,
    needRule: true,
  });
}

/** 详情（needRule=true 回填关联规则） */
export async function getCaptchaDetailApi(id: number) {
  return requestClient.post<CaptchaDTO>('/infra/captcha/detail', {
    id,
    needRule: true,
  });
}

/** 记录状态下拉选项（内置兜底） */
export function getCaptchaStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(CAPTCHA_STATUS_OPTIONS);
}
