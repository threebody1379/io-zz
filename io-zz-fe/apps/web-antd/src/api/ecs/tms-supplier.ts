// 物流供应商（承运商）模块接口
// 对接 ecs-server /ecs/tms/supplier/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）
//
// 关键契约：
// - 一条记录 = 一份承运商配置（type 为路由键，同类型可多份，按 priority / id 取首条）；
//   展示与检索统一用 type + description，档案本身不设业务编码；
// - 接入参数统一放 ext JSON，结构由 type 决定；web-options 的 types[].ext.fields
//   为后端反射参数类（SfConfig / MockConfig）得到的字段元数据（name/type/values），
//   前端据此动态渲染接入参数表单；
// - providerTypes 为已接入 LogisticsProvider 适配器的类型，前端据此区分「可对接承运商」与「仅手工维护」。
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
const OPTIONS_PATH = '/ecs/tms/supplier/web-options';

/** 承运商类型（对应后端 LogisticsSupplier.Type，决定 ext 结构） */
export type TmsSupplierType = 'SF' | 'MOCK';

/** 承运商接入参数（结构随 type 变化，见 TmsSupplierType） */
export type TmsSupplierConfig = Record<string, unknown>;

/** 接入参数字段元数据（后端反射参数类生成） */
export interface TmsSupplierConfigField {
  /** 字段名（与后端参数类属性名一致，也是 ext 的 key） */
  name: string;
  /** Java 简单类型名：String / Boolean / Integer / Long，或枚举简单类名（此时带 values） */
  type: string;
  /** 枚举可选值（仅枚举字段返回） */
  values?: string[];
}

/** web-options 中承运商类型项的扩展信息 */
export interface TmsSupplierTypeExt {
  /** 参数类简单名，如 SfConfig（仅展示用） */
  configClass?: string;
  /** 适配器类简单名，如 SfLogisticsProvider（仅展示用） */
  providerClass?: string;
  /** 参数类字段元数据 */
  fields?: TmsSupplierConfigField[];
}

/** 承运商类型选项（ext 已结构化） */
export type TmsSupplierTypeOption = Omit<WebOption, 'ext'> & {
  ext?: TmsSupplierTypeExt;
};

/** 接入参数表单字段的展示/校验元信息 */
export interface TmsSupplierConfigFieldMeta {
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
 * 各承运商类型接入参数字段的中文标签与校验元信息
 * @description 字段顺序与后端参数类的声明顺序一致；后端 web-options 只提供字段名/类型，
 * 展示文案在前端维护（新增承运商类型时两处一起补）。
 */
export const TMS_SUPPLIER_CONFIG_FIELD_META: Record<
  TmsSupplierType,
  Record<string, TmsSupplierConfigFieldMeta>
> = {
  SF: {
    partnerId: {
      label: '顾客编码(partnerID)',
      required: true,
      placeholder: '顺丰丰桥顾客编码',
    },
    checkWord: {
      label: '校验码(checkWord)',
      required: true,
      textarea: true,
      placeholder: '客户校验码，仅参与签名，不随报文发送',
    },
    monthlyCard: { label: '月结卡号', placeholder: '顺丰月结卡号' },
    endpoint: {
      label: '网关地址',
      placeholder: '留空用生产地址；联调务必显式配置沙箱地址',
    },
    expressTypeId: {
      label: '顺丰产品编码',
      number: true,
      placeholder: '缺省 1（顺丰标快）',
    },
    payMethod: { label: '付款方式', number: true, placeholder: '缺省 1（寄方月结）' },
    phoneLast4: {
      label: '收/寄件人电话后四位',
      placeholder: '路由查询按运单号校验时用',
    },
  },
  MOCK: {
    trackingNoPrefix: { label: '模拟运单号前缀', placeholder: '缺省 MOCK' },
    stepSeconds: {
      label: '状态推进间隔(秒)',
      number: true,
      placeholder: '缺省 300，与状态同步 job 周期对齐',
    },
    terminalStatus: {
      label: '模拟终态',
      placeholder: 'SIGNED / EXCEPTION / CANCELLED，缺省 SIGNED',
    },
  },
};

/** 承运商类型兜底字典（web-options 不可用时使用） */
export const TMS_SUPPLIER_TYPE_OPTIONS: WebOption[] = [
  { code: 'SF', name: '顺丰速运' },
  { code: 'MOCK', name: '模拟承运商（本地联调）' },
];

/**
 * 承运商类型 → 名称（同步，供列表 / 下拉即时展示）
 * @description 档案不存名称字段，展示一律取类型名称；description 仅作为「说明」在档案详情展示。
 */
export function tmsSupplierTypeName(type?: string): string {
  return (
    TMS_SUPPLIER_TYPE_OPTIONS.find((item) => item.code === type)?.name ??
    type ??
    '-'
  );
}

/** 承运商实体 */
export interface LogisticsSupplierDTO extends BaseDTO {
  /** 承运商类型 */
  type?: TmsSupplierType;
  /** 供应商说明 */
  description?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 所属组织ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
  /** 接入参数（结构由 type 决定） */
  ext?: TmsSupplierConfig;
}

/** 承运商分页查询参数 */
export interface LogisticsSupplierPageQuery extends PageParams {
  /** 供应商ID（精确匹配） */
  id?: number;
  /** 供应商说明（模糊匹配） */
  descriptionLike?: string;
  /** 承运商类型（精确匹配） */
  type?: TmsSupplierType;
  /** 状态（精确匹配） */
  status?: EnableStatus;
  /** 所属组织ID */
  orgId?: number;
  /** 查询行数上限（列表下拉用） */
  limitSize?: number;
}

/** 承运商新增/修改参数 */
export interface LogisticsSupplierUpsertParams extends BaseUpsertParams {
  /** 承运商类型（新增必填，创建后不可修改） */
  type?: TmsSupplierType;
  /** 供应商说明 */
  description?: string;
  /** 显示顺序 */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 接入参数（编辑时不传则沿用库中参数） */
  ext?: TmsSupplierConfig;
}

/** 承运商 web-options 原始结构 */
async function tmsSupplierWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 接入参数字段兜底（web-options 未提供 fields 时按本地元信息生成） */
function fallbackConfigFields(type: TmsSupplierType): TmsSupplierConfigField[] {
  return Object.entries(TMS_SUPPLIER_CONFIG_FIELD_META[type] ?? {}).map(
    ([name, meta]) => ({
      name,
      type: meta.bool ? 'Boolean' : meta.number ? 'Integer' : 'String',
    }),
  );
}

/**
 * 承运商字典（web-options 缓存，含内置兜底）
 * @description groups.types[].ext 含 configClass / providerClass / fields，
 * 供表单按类型动态渲染接入参数；groups.providerTypes 为已接入适配器类型。
 */
export function getTmsSupplierWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, tmsSupplierWebOptionsApi).catch(() => ({
    statuses: ENABLE_STATUS_OPTIONS,
    types: TMS_SUPPLIER_TYPE_OPTIONS,
    providerTypes: ['SF', 'MOCK'],
  }));
}

/** 承运商类型选项（ext 结构化，fields 缺失时用本地元信息补齐） */
export function getTmsSupplierTypeOptions(): Promise<TmsSupplierTypeOption[]> {
  return getTmsSupplierWebOptions().then((groups) => {
    const types = (groups.types?.length
      ? groups.types
      : TMS_SUPPLIER_TYPE_OPTIONS) as TmsSupplierTypeOption[];
    return types.map((item) => {
      const ext = (item.ext ?? {}) as TmsSupplierTypeExt;
      return {
        ...item,
        ext: {
          ...ext,
          fields: ext.fields?.length
            ? ext.fields
            : fallbackConfigFields(item.code as TmsSupplierType),
        },
      };
    });
  });
}

/**
 * 解析某承运商类型的接入参数字段（后端字段元数据 + 本地展示/校验元信息）
 * @param type 承运商类型
 * @param typeOptions getTmsSupplierTypeOptions() 的返回值
 */
export function resolveTmsSupplierConfigFields(
  type: TmsSupplierType | undefined,
  typeOptions: TmsSupplierTypeOption[],
): Array<TmsSupplierConfigField & { meta: TmsSupplierConfigFieldMeta }> {
  if (!type) {
    return [];
  }
  const fieldMeta = TMS_SUPPLIER_CONFIG_FIELD_META[type] ?? {};
  const typeOption = typeOptions.find((item) => item.code === type);
  const fields = typeOption?.ext?.fields?.length
    ? typeOption.ext.fields
    : fallbackConfigFields(type);
  return fields.map((field) => ({
    ...field,
    meta: fieldMeta[field.name] ?? { label: field.name },
  }));
}

/** 承运商状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getTmsSupplierStatusOptions(): Promise<WebOption[]> {
  return getTmsSupplierWebOptions()
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 分页查询承运商 */
export async function getLogisticsSupplierPageApi(
  params: LogisticsSupplierPageQuery,
) {
  return requestClient.post<PageResult<LogisticsSupplierDTO>>(
    '/ecs/tms/supplier/page',
    params,
  );
}

/** 承运商列表（用于下拉选项等） */
export async function getLogisticsSupplierListApi(
  params?: LogisticsSupplierPageQuery,
) {
  return requestClient.post<LogisticsSupplierDTO[]>(
    '/ecs/tms/supplier/list',
    params ?? {},
  );
}

/** 承运商详情 */
export async function getLogisticsSupplierDetailApi(id: number) {
  return requestClient.post<LogisticsSupplierDTO>('/ecs/tms/supplier/detail', {
    id,
  });
}

/** 新增/修改承运商（幂等 upsert） */
export async function upsertLogisticsSupplierApi(
  params: LogisticsSupplierUpsertParams,
) {
  return requestClient.post<{ supplier: LogisticsSupplierDTO }>(
    '/ecs/tms/supplier/upsert',
    params,
  );
}
