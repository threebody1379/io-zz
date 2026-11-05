// 支付渠道（pay_channel）模块接口
// 对接 ecs-server /ecs/pay/channel/**（后端 @RequestMapping("/pay/channel")，网关以 /ecs 为服务前缀）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）
//
// 关键契约：
// - 一条记录 = 「某渠道在某个支付场景下的一套参数」，业务方下单按 code 指定渠道；
// - code / type / scene 创建后不可修改（后端 upsert 直接校验并报错），编辑态需禁用；
// - 渠道私有参数统一放 config JSON，结构由 type 决定；web-options 的 types[].ext.fields
//   为后端反射参数类得到的字段元数据（name/type/values），前端据此动态渲染参数表单；
// - 渠道编码唯一；terminalNo 为空表示不绑定终端（后端把空串统一转 null）。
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
const OPTIONS_PATH = '/ecs/pay/channel/web-options';

/** 渠道类型（对应后端 PayChannel.Type，决定 config 结构） */
export type PayChannelType = 'ALIPAY' | 'CASH' | 'MOCK' | 'UNIONPAY' | 'WECHAT';

/** 支付场景（对应后端 PayChannel.Scene） */
export type PayChannelScene =
  | 'APP'
  | 'CASH'
  | 'H5'
  | 'JSAPI'
  | 'MICRO_PAY'
  | 'MINI'
  | 'NATIVE';

/** 渠道特性位（对应后端 PayChannel.Feature） */
export type PayChannelFeature = 'SANDBOX';

/** 渠道参数（结构随 type 变化，见 PayChannelType） */
export type PayChannelConfig = Record<string, unknown>;

/** 渠道参数字段元数据（后端反射参数类生成） */
export interface PayChannelConfigField {
  /** 字段名（与后端参数类属性名一致，也是 config 的 key） */
  name: string;
  /** Java 简单类型名：String / Boolean / Integer，或枚举简单类名（此时带 values） */
  type: string;
  /** 枚举可选值（仅枚举字段返回） */
  values?: string[];
}

/** web-options 中渠道类型项的扩展信息 */
export interface PayChannelTypeExt {
  /** 参数类简单名，如 WechatChannelConfig（仅展示用） */
  configClass?: string;
  /** 参数类字段元数据 */
  fields?: PayChannelConfigField[];
}

/** 渠道类型选项（ext 已结构化） */
export type PayChannelTypeOption = Omit<WebOption, 'ext'> & {
  ext?: PayChannelTypeExt;
};

/** 渠道参数表单字段的展示/校验元信息 */
export interface PayChannelConfigFieldMeta {
  /** 表单标签 */
  label: string;
  /** 是否必填（与后端各参数类 check() 对齐） */
  required?: boolean;
  /** 密钥/证书类长文本，使用多行输入 */
  textarea?: boolean;
  /** 布尔开关字段 */
  bool?: boolean;
  /** 数字字段 */
  number?: boolean;
  /** 输入占位提示 */
  placeholder?: string;
}

/**
 * 各渠道类型参数字段的中文标签与校验元信息
 * @description 字段顺序与后端 config 类的声明顺序一致；后端 web-options 只提供字段名/类型，
 * 展示文案在前端维护（新增渠道类型时两处一起补）。
 */
export const PAY_CHANNEL_CONFIG_FIELD_META: Record<
  PayChannelType,
  Record<string, PayChannelConfigFieldMeta>
> = {
  WECHAT: {
    appId: {
      label: '应用 AppID',
      required: true,
      placeholder: '公众号 / 小程序 / 开放平台 AppID',
    },
    mchId: { label: '商户号', required: true, placeholder: '微信支付商户号' },
    apiV3Key: {
      label: 'APIv3 密钥',
      required: true,
      placeholder: '32 位密钥，用于回调报文 AES-256-GCM 解密',
    },
    serialNo: {
      label: '商户证书序列号',
      required: true,
      placeholder: '请求签名头 Wechatpay-Serial',
    },
    privateKey: {
      label: '商户 API 私钥',
      required: true,
      textarea: true,
      placeholder: 'PKCS#8 私钥文本，含 -----BEGIN PRIVATE KEY----- 头尾',
    },
    platformPublicKey: {
      label: '微信支付公钥',
      required: true,
      textarea: true,
      placeholder: 'PEM 或纯 Base64，用于回调验签',
    },
    platformSerialNo: {
      label: '微信支付公钥 ID',
      required: true,
      placeholder: '与回调头 Wechatpay-Serial 比对',
    },
    apiBaseUrl: {
      label: 'API 网关地址',
      placeholder: '留空使用微信官方默认地址',
    },
    callbackUrl: {
      label: '异步通知地址',
      placeholder: 'https://example.com/ecs/pay/callback/wechat/{code}',
    },
  },
  ALIPAY: {
    appId: { label: '应用 AppID', required: true },
    privateKey: {
      label: '应用私钥',
      required: true,
      textarea: true,
      placeholder: '应用私钥文本（RSA2）',
    },
    alipayPublicKey: {
      label: '支付宝公钥',
      required: true,
      textarea: true,
      placeholder: '支付宝公钥文本，用于回调验签',
    },
    gateway: {
      label: '网关地址',
      placeholder: '留空使用 https://openapi.alipay.com/gateway.do',
    },
    callbackUrl: {
      label: '异步通知地址',
      placeholder: 'https://example.com/ecs/pay/callback/alipay/{code}',
    },
  },
  UNIONPAY: {
    merchantId: { label: '银联商户号', required: true },
    certPath: {
      label: '签名证书',
      required: true,
      textarea: true,
      placeholder: '证书路径或证书内容',
    },
    certPassword: { label: '证书密码', placeholder: '签名证书密码' },
    callbackUrl: { label: '异步通知地址' },
  },
  MOCK: {
    autoSuccess: {
      label: '下单直接返回成功',
      bool: true,
      placeholder: '关闭时保持待支付，由 /callback 驱动',
    },
    signKey: {
      label: '回调签名密钥',
      required: true,
      placeholder: '至少 8 位，回调头 Mock-Signature 需与此一致',
    },
  },
  // 现金渠道无外部参数：终端、优先级、状态都在渠道主表
  CASH: {
    remark: {
      label: '收款备注（选填）',
      placeholder: '如：门店收银台现金 / 找零备用金',
    },
  },
};

/** 渠道类型兜底字典（web-options 不可用时使用） */
export const PAY_CHANNEL_TYPE_OPTIONS: WebOption[] = [
  { code: 'WECHAT', name: '微信支付' },
  { code: 'ALIPAY', name: '支付宝' },
  { code: 'UNIONPAY', name: '银联支付' },
  { code: 'MOCK', name: '模拟支付（本地联调）' },
  { code: 'CASH', name: '现金支付（门店现结）' },
];

/** 支付场景兜底字典 */
export const PAY_CHANNEL_SCENE_OPTIONS: WebOption[] = [
  { code: 'JSAPI', name: '公众号支付' },
  { code: 'MINI', name: '小程序支付' },
  { code: 'APP', name: 'APP支付' },
  { code: 'H5', name: '手机网站支付' },
  { code: 'NATIVE', name: '主扫-扫码支付' },
  { code: 'MICRO_PAY', name: '被扫-付款码支付' },
  { code: 'CASH', name: '现金收款' },
];

/** 渠道特性兜底字典 */
export const PAY_CHANNEL_FEATURE_OPTIONS: WebOption[] = [
  { code: 'SANDBOX', name: '沙箱环境' },
];

/** 渠道实体 */
export interface PayChannelDTO extends BaseDTO {
  /** 渠道编码（业务唯一，下单时按此选择渠道，创建后不可修改） */
  code?: string;
  /** 渠道名称 */
  name?: string;
  /** 渠道类型（创建后不可修改） */
  type?: PayChannelType;
  /** 支付场景（创建后不可修改） */
  scene?: PayChannelScene;
  /** 绑定的收银终端号（可选，线下主扫 / 被扫场景使用） */
  terminalNo?: string;
  /** 渠道说明 */
  description?: string;
  /** 渠道参数（结构由 type 决定） */
  config?: PayChannelConfig;
  /** 状态 */
  status?: EnableStatus;
  /** 优先级（数值越大越优先） */
  priority?: number;
  /** 所属组织 ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
  /** 已启用的特性（后端按 feature 位计算得出，只读） */
  features?: PayChannelFeature[];
}

/** 渠道分页查询参数 */
export interface PayChannelPageQuery extends PageParams {
  /** 渠道 ID（精确匹配） */
  id?: number;
  /** 渠道编码（精确匹配） */
  code?: string;
  /** 渠道名称（模糊匹配） */
  nameLike?: string;
  /** 渠道类型（精确匹配） */
  type?: PayChannelType;
  /** 支付场景（精确匹配） */
  scene?: PayChannelScene;
  /** 绑定终端号（精确匹配） */
  terminalNo?: string;
  /** 状态（精确匹配） */
  status?: EnableStatus;
  /** 排序，形如 priority__DESC；缺省后端按 priority DESC, id DESC */
  sort?: string[];
}

/** 渠道列表查询参数（不分页） */
export type PayChannelListQuery = {
  /** 最多返回条数（后端默认 200） */
  limitSize?: number;
} & Omit<
  PayChannelPageQuery,
  'page' | 'pageSize' | 'sort'
>;

/**
 * 渠道新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * 新增时 code/name/type/scene/config 必填；编辑时 code/type/scene 不允许变更（不要传）。
 * enabledFeatures / disabledFeatures 为特性位叠加语义，二者可同时传。
 */
export interface PayChannelUpsertParams extends BaseUpsertParams {
  /** 渠道编码（新增必填，创建后不可修改） */
  code?: string;
  /** 渠道名称（必填） */
  name?: string;
  /** 渠道类型（新增必填，创建后不可修改） */
  type?: PayChannelType;
  /** 支付场景（新增必填，创建后不可修改） */
  scene?: PayChannelScene;
  /** 绑定终端号（不传或空串表示不绑定） */
  terminalNo?: string;
  /** 渠道说明 */
  description?: string;
  /** 渠道参数（编辑时不传则沿用库中参数） */
  config?: PayChannelConfig;
  /** 状态（新增缺省 ENABLE） */
  status?: EnableStatus;
  /** 优先级（新增缺省 0） */
  priority?: number;
  /** 需要启用的特性 */
  enabledFeatures?: PayChannelFeature[];
  /** 需要禁用的特性 */
  disabledFeatures?: PayChannelFeature[];
}

/** 渠道 web-options 原始结构 */
async function payChannelWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 渠道参数类字段兜底（web-options 未提供 fields 时按本地元信息生成） */
function fallbackConfigFields(type: PayChannelType): PayChannelConfigField[] {
  return Object.entries(PAY_CHANNEL_CONFIG_FIELD_META[type] ?? {}).map(
    ([name, meta]) => ({ name, type: meta.bool ? 'Boolean' : 'String' }),
  );
}

/**
 * 渠道字典（web-options 缓存，含内置兜底）
 * @description groups.types[].ext 含 configClass 与 fields，供表单按类型动态渲染参数
 */
export function getPayChannelWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, payChannelWebOptionsApi).catch(() => ({
    types: PAY_CHANNEL_TYPE_OPTIONS,
    scenes: PAY_CHANNEL_SCENE_OPTIONS,
    statuses: ENABLE_STATUS_OPTIONS,
    features: PAY_CHANNEL_FEATURE_OPTIONS,
  }));
}

/** 渠道类型选项（ext 结构化，fields 缺失时用本地元信息补齐） */
export function getPayChannelTypeOptions(): Promise<PayChannelTypeOption[]> {
  return getPayChannelWebOptions().then((groups) => {
    const types = (groups.types?.length
      ? groups.types
      : PAY_CHANNEL_TYPE_OPTIONS) as PayChannelTypeOption[];
    return types.map((item) => {
      const ext = (item.ext ?? {}) as PayChannelTypeExt;
      return {
        ...item,
        ext: {
          ...ext,
          fields: ext.fields?.length
            ? ext.fields
            : fallbackConfigFields(item.code as PayChannelType),
        },
      };
    });
  });
}

/**
 * 解析某渠道类型的参数表单字段（后端字段元数据 + 本地展示/校验元信息）
 * @param type 渠道类型
 * @param typeOptions getPayChannelTypeOptions() 的返回值
 */
export function resolvePayChannelConfigFields(
  type: PayChannelType | undefined,
  typeOptions: PayChannelTypeOption[],
): Array<PayChannelConfigField & { meta: PayChannelConfigFieldMeta }> {
  if (!type) {
    return [];
  }
  const fieldMeta = PAY_CHANNEL_CONFIG_FIELD_META[type] ?? {};
  const typeOption = typeOptions.find((item) => item.code === type);
  const fields = typeOption?.ext?.fields?.length
    ? typeOption.ext.fields
    : fallbackConfigFields(type);
  return fields.map((field) => ({
    ...field,
    meta: fieldMeta[field.name] ?? { label: field.name },
  }));
}

/** 渠道状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getPayChannelStatusOptions(): Promise<WebOption[]> {
  return getPayChannelWebOptions()
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 分页查询渠道 */
export async function getPayChannelPageApi(params: PayChannelPageQuery) {
  return requestClient.post<PageResult<PayChannelDTO>>(
    '/ecs/pay/channel/page',
    params,
  );
}

/** 渠道列表（不分页，用于下拉选项等） */
export async function getPayChannelListApi(params?: PayChannelListQuery) {
  return requestClient.post<PayChannelDTO[]>(
    '/ecs/pay/channel/list',
    params ?? {},
  );
}

/** 渠道详情（后端 detail 复用 list 的过滤条件，按 id 取首条） */
export async function getPayChannelDetailApi(id: number) {
  return requestClient.post<PayChannelDTO>('/ecs/pay/channel/detail', { id });
}

/** 新增/修改渠道（幂等 upsert） */
export async function upsertPayChannelApi(params: PayChannelUpsertParams) {
  return requestClient.post<{ channel: PayChannelDTO }>(
    '/ecs/pay/channel/upsert',
    params,
  );
}
