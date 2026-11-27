// SNS 账号（sns_external_account）模块接口
// 对接 sns-server /account/**（网关前缀 /sns，本地代理 /api/sns → http://localhost:8101）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）
//
// 关键契约：
// - platform / accountType / platformAccountId 是账号两级标识，创建后不可修改；
// - appSecret 加密存储、对外打码，编辑时留空表示沿用原凭证；
// - config 结构由 accountType 决定，web-options 的 accountTypes[].ext.fields
//   为后端反射配置类得到的字段元数据（name/type/values），前端据此动态渲染；
// - appId / nickname / avatarUrl 是 NOT NULL 列，清空传空串；config / remark 可空，
//   需要置空时传 updateNullFields: ['config'] / ['remark']。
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

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/sns/account/web-options';

/** 平台大类（对应后端 Account.Platform） */
export type SnsAccountPlatform = 'WECHAT' | 'XIAOHONGSHU';

/** 账号细分类型（对应后端 Account.AccountType） */
export type SnsAccountType =
  | 'MINI_PROGRAM'
  | 'OFFICIAL_ACCOUNT'
  | 'SERVICE_ACCOUNT'
  | 'XHS_ENTERPRISE'
  | 'XHS_PERSONAL';

/** 账号类型专属配置（非敏感字段，结构随 accountType 变化） */
export type SnsAccountConfig = Record<string, unknown>;

/** 配置字段元数据（后端反射配置类生成） */
export interface SnsAccountConfigField {
  /** 字段名（与后端配置类属性名一致，也是 config 的 key） */
  name: string;
  /** Java 简单类型名：String / Boolean / Integer，或枚举简单类名（此时带 values） */
  type: string;
  /** 枚举可选值（仅枚举字段返回） */
  values?: string[];
}

/** web-options 中账号类型项的扩展信息 */
export interface SnsAccountTypeExt {
  /** 配置类简单名，如 WechatAccountConfig（仅展示用） */
  configClass?: string;
  /** 配置类字段元数据 */
  fields?: SnsAccountConfigField[];
}

/** 账号类型选项（ext 已结构化） */
export type SnsAccountTypeOption = Omit<WebOption, 'ext'> & {
  ext?: SnsAccountTypeExt;
};

/** 配置字段的展示元信息（中文文案在前端维护，新增类型时与后端配置类同步补） */
export interface SnsAccountConfigFieldMeta {
  label: string;
  placeholder?: string;
  textarea?: boolean;
}

/** 账号类型 → 所属平台（新增时按平台收敛类型下拉） */
export const SNS_ACCOUNT_TYPE_PLATFORM: Record<SnsAccountType, SnsAccountPlatform> = {
  MINI_PROGRAM: 'WECHAT',
  SERVICE_ACCOUNT: 'WECHAT',
  OFFICIAL_ACCOUNT: 'WECHAT',
  XHS_PERSONAL: 'XIAOHONGSHU',
  XHS_ENTERPRISE: 'XIAOHONGSHU',
};

const WECHAT_CONFIG_META: Record<string, SnsAccountConfigFieldMeta> = {
  scene: { label: '场景值', placeholder: '小程序场景值 / 微信场景参数' },
  componentAppId: { label: '开放平台 AppID', placeholder: '第三方平台 AppID（非密钥）' },
  redirectUri: { label: 'OAuth 回调地址', placeholder: 'https://example.com/sns/callback' },
};

const XHS_CONFIG_META: Record<string, SnsAccountConfigFieldMeta> = {
  site: { label: '站点 / 区域', placeholder: '如：CN' },
  channel: { label: '渠道标识', placeholder: '如：OFFICIAL' },
};

/**
 * 各账号类型配置字段的中文标签与提示，字段顺序与后端配置类一致。
 */
export const SNS_ACCOUNT_CONFIG_FIELD_META: Record<
  SnsAccountType,
  Record<string, SnsAccountConfigFieldMeta>
> = {
  MINI_PROGRAM: WECHAT_CONFIG_META,
  SERVICE_ACCOUNT: WECHAT_CONFIG_META,
  OFFICIAL_ACCOUNT: WECHAT_CONFIG_META,
  XHS_PERSONAL: XHS_CONFIG_META,
  XHS_ENTERPRISE: XHS_CONFIG_META,
};

/** 平台兜底字典（web-options 不可用时使用） */
export const SNS_ACCOUNT_PLATFORM_OPTIONS: WebOption[] = [
  { code: 'WECHAT', name: '微信' },
  { code: 'XIAOHONGSHU', name: '小红书' },
];

/** 账号类型兜底字典 */
export const SNS_ACCOUNT_TYPE_OPTIONS: WebOption[] = [
  { code: 'MINI_PROGRAM', name: '微信小程序' },
  { code: 'SERVICE_ACCOUNT', name: '微信服务号' },
  { code: 'OFFICIAL_ACCOUNT', name: '微信公众号' },
  { code: 'XHS_PERSONAL', name: '小红书个人号' },
  { code: 'XHS_ENTERPRISE', name: '小红书企业号' },
];

/** SNS 账号实体 */
export interface SnsAccountDTO extends BaseDTO {
  /** 平台大类 */
  platform?: SnsAccountPlatform;
  /** 账号细分类型 */
  accountType?: SnsAccountType;
  /** 平台账号 ID（与平台、账号类型共同构成租户内唯一键） */
  platformAccountId?: string;
  /** 开发信息 appId */
  appId?: string;
  /** 应用密钥（后端打码，编辑留空表示不修改） */
  appSecret?: string;
  /** 账号昵称 */
  nickname?: string;
  /** 头像地址 */
  avatarUrl?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 账号类型专属配置（非敏感字段） */
  config?: SnsAccountConfig;
  /** 备注 */
  remark?: string;
}

/** 分页查询参数 */
export interface SnsAccountPageQuery extends PageParams {
  id?: number;
  /** 平台（精确匹配） */
  platform?: SnsAccountPlatform;
  /** 账号类型（精确匹配） */
  accountType?: SnsAccountType;
  /** 平台账号 ID（精确匹配） */
  platformAccountId?: string;
  /** 状态（精确匹配） */
  status?: EnableStatus;
  /** 昵称（模糊匹配） */
  nicknameLike?: string;
  /** 关键字：同时匹配昵称 / 平台账号ID / appId（OR） */
  keyword?: string;
  /** 排序，形如 id__DESC；缺省后端按 id DESC */
  sort?: string[];
}

/** 列表查询参数（不分页） */
export type SnsAccountListQuery = {
  /** 最多返回条数（后端默认 200） */
  limitSize?: number;
} & Omit<SnsAccountPageQuery, 'page' | 'pageSize' | 'sort'>;

/** 新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface SnsAccountUpsertParams extends BaseUpsertParams {
  platform: SnsAccountPlatform;
  accountType: SnsAccountType;
  platformAccountId: string;
  appId?: string;
  /** 新增必填；编辑留空表示不修改 */
  appSecret?: string;
  nickname?: string;
  avatarUrl?: string;
  status?: EnableStatus;
  /** 按账号类型渲染的非敏感配置，编辑时不传沿用原值 */
  config?: SnsAccountConfig;
  remark?: string;
  /** 需要显式置空的实体属性名（仅 config / remark） */
  updateNullFields?: string[];
}

/** web-options 原始结构 */
async function snsAccountWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 配置字段兜底（web-options 未提供 fields 时按本地元信息生成） */
function fallbackConfigFields(type: SnsAccountType): SnsAccountConfigField[] {
  return Object.keys(SNS_ACCOUNT_CONFIG_FIELD_META[type] ?? {}).map((name) => ({
    name,
    type: 'String',
  }));
}

/** 账号 web-options（含内置兜底） */
export function getSnsAccountWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, snsAccountWebOptionsApi).catch(() => ({
    platforms: SNS_ACCOUNT_PLATFORM_OPTIONS,
    accountTypes: SNS_ACCOUNT_TYPE_OPTIONS,
    statuses: ENABLE_STATUS_OPTIONS,
  }));
}

/** 平台下拉选项 */
export function getSnsAccountPlatformOptions(): Promise<WebOption[]> {
  return getSnsAccountWebOptions().then((groups) =>
    groups.platforms?.length ? groups.platforms : SNS_ACCOUNT_PLATFORM_OPTIONS,
  );
}

/** 状态下拉选项 */
export function getSnsAccountStatusOptions(): Promise<WebOption[]> {
  return getSnsAccountWebOptions().then((groups) =>
    groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
  );
}

/** 账号类型选项（ext 结构化，fields 缺失时用本地元信息补齐） */
export function getSnsAccountTypeOptions(): Promise<SnsAccountTypeOption[]> {
  return getSnsAccountWebOptions().then((groups) => {
    const types = (groups.accountTypes?.length
      ? groups.accountTypes
      : SNS_ACCOUNT_TYPE_OPTIONS) as SnsAccountTypeOption[];
    return types.map((item) => {
      const ext = (item.ext ?? {}) as SnsAccountTypeExt;
      return {
        ...item,
        ext: {
          ...ext,
          fields: ext.fields?.length
            ? ext.fields
            : fallbackConfigFields(item.code as SnsAccountType),
        },
      };
    });
  });
}

/** 按平台过滤账号类型选项 */
export function getSnsAccountTypesByPlatform(
  platform: SnsAccountPlatform | undefined,
  typeOptions: SnsAccountTypeOption[],
): SnsAccountTypeOption[] {
  if (!platform) {
    return typeOptions;
  }
  return typeOptions.filter(
    (item) => SNS_ACCOUNT_TYPE_PLATFORM[item.code as SnsAccountType] === platform,
  );
}

/**
 * 解析某账号类型的配置表单字段（后端字段元数据 + 本地展示元信息）
 */
export function resolveSnsAccountConfigFields(
  type: SnsAccountType | undefined,
  typeOptions: SnsAccountTypeOption[],
): Array<SnsAccountConfigField & { meta: SnsAccountConfigFieldMeta }> {
  if (!type) {
    return [];
  }
  const fieldMeta = SNS_ACCOUNT_CONFIG_FIELD_META[type] ?? {};
  const typeOption = typeOptions.find((item) => item.code === type);
  const fields = typeOption?.ext?.fields?.length
    ? typeOption.ext.fields
    : fallbackConfigFields(type);
  return fields.map((field) => ({
    ...field,
    meta: fieldMeta[field.name] ?? { label: field.name },
  }));
}

/** 分页查询账号 */
export async function getSnsAccountPageApi(params: SnsAccountPageQuery) {
  return requestClient.post<PageResult<SnsAccountDTO>>('/sns/account/page', params);
}

/** 账号列表（不分页，用于下拉选项等） */
export async function getSnsAccountListApi(params?: SnsAccountListQuery) {
  return requestClient.post<SnsAccountDTO[]>('/sns/account/list', params ?? {});
}

/** 账号详情（后端 detail 复用 list 的过滤条件，按 id 取首条） */
export async function getSnsAccountDetailApi(id: number) {
  return requestClient.post<SnsAccountDTO>('/sns/account/detail', { id });
}

/** 新增/修改账号（幂等 upsert） */
export async function upsertSnsAccountApi(params: SnsAccountUpsertParams) {
  return requestClient.post<{ account: SnsAccountDTO }>('/sns/account/upsert', params);
}
