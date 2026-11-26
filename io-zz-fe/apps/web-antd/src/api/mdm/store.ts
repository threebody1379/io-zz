// 店铺主档（md_store）模块接口
// 对接 mdm-server /store/**（网关前缀 /mdm，服务内路径 /store/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入，前端不传
// 关键语义：
// - 编码 code 租户内唯一、创建后不可变，未传时由 infra 发号器按场景 MD_STORE 生成；
// - 更新（含仅改子表）必须回传列表/详情拿到的 version（聚合乐观锁）；
// - 子表 contacts / addresses / attachments 在 upsert 中全量覆盖：
//   传 null 不修改，传空数组清空，传列表即最终集合；
// - 可置空列仅 categoryId / phone / shortName / address / remark，清除已有值时通过 updateNullFields 显式声明；
// - storeType 创建后不可修改；config 为类型化参数 JSON，结构由 web-options 的 storeTypes[].ext.fields 下发；
// - OFFLINE.config：terminalNo + 省市区名称/编码；ONLINE.config：platformType；VIRTUAL 无专属参数；
// - phone 空串由后端规范化为 NULL；主联系人 / 默认地址各最多一条（feature 位）；
// - phone / email / contactPhone 加密存储，只支持等值检索，变更日志快照自动掩码；
// - 门店主数据即业务侧履约门店：ECS 订单 / 支付只存 md_store.id，线下门店按 storeType=OFFLINE 筛选。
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
const OPTIONS_PATH = '/mdm/store/web-options';

/** 店铺类型（对应后端 Store.StoreType） */
export type StoreType = 'OFFLINE' | 'ONLINE' | 'VIRTUAL';

/** 附件文件类型（对应后端 foundation Attachment.FileTypeEnum，与物料共用） */
export type StoreFileType = 'DOC' | 'IMAGE' | 'OTHER' | 'VIDEO';

/** 店铺类型内置兜底字典（与后端 StoreType 中文 desc 对齐） */
export const STORE_TYPE_OPTIONS: WebOption[] = [
  { code: 'ONLINE', name: '线上' },
  { code: 'OFFLINE', name: '线下' },
  { code: 'VIRTUAL', name: '虚拟' },
];

/** 附件文件类型内置兜底字典 */
export const STORE_FILE_TYPE_OPTIONS: WebOption[] = [
  { code: 'IMAGE', name: '图片' },
  { code: 'VIDEO', name: '视频' },
  { code: 'DOC', name: '文档' },
  { code: 'OTHER', name: '其它' },
];

/** 店铺参数（结构随 storeType 变化，见 StoreType） */
export type StoreConfig = Record<string, unknown>;

/** 店铺参数字段元数据（后端反射参数类生成） */
export interface StoreConfigField {
  /** 字段名（与后端参数类属性名一致，也是 config 的 key） */
  name: string;
  /** Java 简单类型名，枚举字段额外带 values */
  type: string;
  /** 枚举可选值（仅枚举字段返回） */
  values?: string[];
}

/** web-options 中店铺类型项的扩展信息（兼容 WebOption.ext 的索引签名） */
export type StoreTypeExt = Record<string, unknown> & {
  /** 参数类简单名，如 OfflineStoreConfig（仅展示用） */
  configClass?: string;
  /** 参数类字段元数据 */
  fields?: StoreConfigField[];
};

/** 店铺类型选项（ext 已结构化） */
export type StoreTypeOption = Omit<WebOption, 'ext'> & {
  ext?: StoreTypeExt;
};

/** 参数字段的展示/校验元信息（后端只给字段名与类型，中文在此维护） */
export interface StoreConfigFieldMeta {
  /** 表单标签 */
  label: string;
  /** 是否必填（与后端各参数类 check() 对齐） */
  required?: boolean;
  /** 输入占位提示 */
  placeholder?: string;
  /** 省市区字段：表单用 RegionPicker 统一渲染，不单独生成 Input */
  region?: boolean;
  /** 枚举值中文映射 */
  valueLabels?: Record<string, string>;
}

/**
 * 各店铺类型参数字段的中文标签与校验元信息
 * @description 后端 web-options 只提供字段名/类型/枚举值，展示文案在此维护（新增类型时两处一起补）
 */
export const STORE_CONFIG_FIELD_META: Record<
  StoreType,
  Record<string, StoreConfigFieldMeta>
> = {
  ONLINE: {
    platformType: {
      label: '线上平台类型',
      required: true,
      valueLabels: {
        TAOBAO: '淘宝',
        JD: '京东',
        DOUYIN: '抖音',
        PDD: '拼多多',
        OTHER: '其他',
      },
    },
  },
  OFFLINE: {
    terminalNo: {
      label: '收银终端号',
      required: true,
      placeholder: '请输入线下收银终端号',
    },
    province: { label: '省', region: true },
    provinceCode: { label: '省编码', region: true },
    city: { label: '市', region: true },
    cityCode: { label: '市编码', region: true },
    district: { label: '区/县', region: true },
    districtCode: { label: '区/县编码', region: true },
  },
  VIRTUAL: {},
};

/** 店铺联系人 */
export interface StoreContactInput {
  /** 联系人行 ID：修改时透传，新增不传 */
  id?: number;
  /** 联系人姓名（必填） */
  name: string;
  /** 所属部门 */
  department?: string;
  /** 联系电话（加密存储） */
  phone?: string;
  /** 联系邮箱（加密存储） */
  email?: string;
  /** 是否主联系人（每店铺最多一条） */
  isPrimary?: boolean;
  /** 显示顺序 */
  priority?: number;
}

/** 店铺地址（复用 foundation 地址表，refType=STORE，字段参照 MemberAddress） */
export interface StoreAddressInput {
  /** 地址行 ID：修改时透传，新增不传 */
  id?: number;
  /** 联系人（必填） */
  contactName: string;
  /** 联系电话（加密存储） */
  contactPhone?: string;
  /** 省 */
  province?: string;
  /** 省编码（region.code） */
  provinceCode?: string;
  /** 市 */
  city?: string;
  /** 市编码（region.code） */
  cityCode?: string;
  /** 区/县 */
  district?: string;
  /** 区/县编码（region.code） */
  districtCode?: string;
  /** 镇/乡/街道 */
  town?: string;
  /** 镇编码（region.code） */
  townCode?: string;
  /** 详细地址（必填） */
  detail: string;
  /** 是否默认地址（每店铺最多一条） */
  isDefault?: boolean;
  /** 显示顺序 */
  priority?: number;
}

/** 店铺附件（复用 foundation 附件表，refType=STORE） */
export interface StoreAttachmentInput {
  id?: number;
  name: string;
  fileType?: StoreFileType;
  url: string;
  priority?: number;
}

/** 变更日志（与物料共用 md_log，refType 支持 STORE） */
export interface StoreLogDTO {
  id: number;
  refType?: string;
  refId?: number;
  action?: string;
  summary?: string;
  oldValue?: string;
  newValue?: string;
  creator?: string;
  createTime?: string;
}

/** 店铺实体 */
export interface StoreDTO extends BaseDTO {
  /** 店铺编码（租户内唯一，创建后不可变） */
  code?: string;
  /** 店铺名称 */
  name: string;
  /** 店铺简称 */
  shortName?: string;
  /** 店铺类型 */
  storeType?: StoreType;
  /** 店铺分类 ID（md_category.id，type = STORE） */
  categoryId?: number;
  /** 联系电话（加密，脱敏展示） */
  phone?: string;
  /** 店铺地址 */
  address?: string;
  /** 备注 */
  remark?: string;
  /** 类型化参数（结构由 storeType 决定） */
  config?: StoreConfig;
  /** 状态 */
  status?: EnableStatus;
  /** 乐观锁版本号（更新必须回传） */
  version?: number;
  /** 联系人（needContacts=true 时装配） */
  contacts?: StoreContactInput[];
  /** 地址（needAddresses=true 时装配） */
  addresses?: StoreAddressInput[];
  /** 附件（needAttachments=true 时装配） */
  attachments?: StoreAttachmentInput[];
  /** 变更日志（needLogs=true 时装配） */
  logs?: StoreLogDTO[];
}

/** 店铺查询参数 */
export interface StoreQuery {
  id?: number;
  ids?: number[];
  code?: string;
  codeLike?: string;
  /** 联系电话精确匹配（加密列等值检索） */
  phone?: string;
  storeType?: StoreType;
  categoryId?: number;
  status?: EnableStatus;
  /** 关键字：同时匹配 code / name / short_name（OR） */
  keyword?: string;
  /** 是否装配联系人 */
  needContacts?: boolean;
  /** 是否装配地址 */
  needAddresses?: boolean;
  /** 是否装配附件 */
  needAttachments?: boolean;
  /** 是否装配变更日志 */
  needLogs?: boolean;
  limitSize?: number;
}

/** 店铺分页查询参数 */
export interface StorePageQuery extends StoreQuery, PageParams {
  sort?: string[];
}

/** 店铺新增/修改参数 */
export interface StoreUpsertParams extends BaseUpsertParams {
  /** 店铺编码（新增可留空由后端生成；编辑禁用） */
  code?: string;
  /** 店铺名称（必填） */
  name: string;
  shortName?: string;
  storeType?: StoreType;
  categoryId?: number;
  phone?: string;
  address?: string;
  remark?: string;
  /** 类型化参数：更新不传表示不修改；结构由 storeType 决定 */
  config?: StoreConfig;
  status?: EnableStatus;
  /** 乐观锁版本号（更新必传） */
  version?: number;
  /** 联系人：null 不改、空数组清空、有值全量覆盖 */
  contacts?: StoreContactInput[];
  /** 地址：同上 */
  addresses?: StoreAddressInput[];
  /** 附件：同上 */
  attachments?: StoreAttachmentInput[];
  /** 需要显式置空的实体属性名（仅 categoryId / phone / shortName / address / remark） */
  updateNullFields?: string[];
}

/** 店铺字典（web-options） */
async function storeWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询店铺 */
export async function getStorePageApi(params: StorePageQuery) {
  return requestClient.post<PageResult<StoreDTO>>('/mdm/store/page', params);
}

/** 店铺列表 */
export async function getStoreListApi(params?: StoreQuery) {
  return requestClient.post<StoreDTO[]>('/mdm/store/list', params ?? {});
}

/** 店铺详情（子表按需装配） */
export async function getStoreDetailApi(
  id: number,
  params?: Omit<StoreQuery, 'id'>,
) {
  return requestClient.post<StoreDTO>('/mdm/store/detail', {
    id,
    ...params,
  });
}

/** 新增/修改店铺（幂等 upsert） */
export async function upsertStoreApi(params: StoreUpsertParams) {
  return requestClient.post<{ store: StoreDTO }>('/mdm/store/upsert', params);
}

/** 店铺 web-options（含内置兜底） */
export function getStoreWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, storeWebOptionsApi).catch(() => ({
    storeTypes: STORE_TYPE_OPTIONS,
    fileTypes: STORE_FILE_TYPE_OPTIONS,
    statuses: ENABLE_STATUS_OPTIONS,
  }));
}

/** 参数字段兜底（web-options 未提供 fields 时按本地元信息生成） */
function fallbackStoreConfigFields(type: StoreType): StoreConfigField[] {
  return Object.entries(STORE_CONFIG_FIELD_META[type] ?? {}).map(
    ([name, meta]) => ({
      name,
      type: meta.valueLabels ? 'OnlinePlatformType' : 'String',
      ...(meta.valueLabels ? { values: Object.keys(meta.valueLabels) } : {}),
    }),
  );
}

/** 店铺类型下拉选项（ext 结构化，fields 缺失时用本地元信息补齐） */
export function getStoreTypeOptions(): Promise<StoreTypeOption[]> {
  return getStoreWebOptions().then((groups) => {
    const types = (
      groups.storeTypes?.length ? groups.storeTypes : STORE_TYPE_OPTIONS
    ) as StoreTypeOption[];
    return types.map((item) => {
      const ext = (item.ext ?? {}) as StoreTypeExt;
      return {
        ...item,
        ext: {
          ...ext,
          fields: ext.fields?.length
            ? ext.fields
            : fallbackStoreConfigFields(item.code as StoreType),
        },
      };
    });
  });
}

/**
 * 解析某店铺类型的参数表单字段（后端字段元数据 + 本地展示/校验元信息）
 */
export function resolveStoreConfigFields(
  type: StoreType | undefined,
  typeOptions: StoreTypeOption[],
): Array<StoreConfigField & { meta: StoreConfigFieldMeta }> {
  if (!type) {
    return [];
  }
  const fieldMeta = STORE_CONFIG_FIELD_META[type] ?? {};
  const typeOption = typeOptions.find((item) => item.code === type);
  const fields = typeOption?.ext?.fields?.length
    ? typeOption.ext.fields
    : fallbackStoreConfigFields(type);
  return fields.map((field) => ({
    ...field,
    meta: fieldMeta[field.name] ?? { label: field.name },
  }));
}

/** 附件文件类型下拉选项 */
export function getStoreFileTypeOptions(): Promise<WebOption[]> {
  return getStoreWebOptions()
    .then((groups) =>
      groups.fileTypes?.length ? groups.fileTypes : STORE_FILE_TYPE_OPTIONS,
    )
    .catch(() => STORE_FILE_TYPE_OPTIONS);
}

/** 状态下拉选项 */
export function getStoreStatusOptions(): Promise<WebOption[]> {
  return getStoreWebOptions()
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
