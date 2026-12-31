// 物料主档（md_material）模块接口
// 对接 mdm-server /material/**（网关前缀 /mdm，服务内路径 /material/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入，前端不传
// 关键语义：
// - 编码 code 租户内唯一、创建后不可变，未传时由 infra 发号器按场景 MD_MATERIAL 生成；
// - 更新（含仅改子表）必须回传列表/详情拿到的 version（聚合乐观锁）；
// - 子表 barcodes / attrValues / unitConversions / attachments 在 upsert 中全量覆盖：
//   传 null 不修改，传空数组清空，传列表即最终集合；
// - 可置空列仅 length/width/height/volume/weight/categoryId/brandId/shelfLifeDays，
//   清除已有值时通过 updateNullFields 显式声明实体属性名；
// - 条码的 unitCode 必须等于物料基础单位或已配置换算的辅助单位；
// - 属性取值 attrValue 为业务原文：MULTI_SELECT 存 JSON 数组文本，NUMBER/DATE 存格式化文本。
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
const OPTIONS_PATH = '/mdm/material/web-options';

/** 物料类型（对应后端 Material.MaterialType） */
export type MaterialType =
  | 'CONSUMABLE'
  | 'FG'
  | 'PACK'
  | 'RAW'
  | 'VIRTUAL'
  | 'WIP';

/** 危化等级（对应后端 Material.HazardLevel） */
export type MaterialHazardLevel =
  | 'CORROSIVE'
  | 'EXPLOSIVE'
  | 'FLAMMABLE_GAS'
  | 'FLAMMABLE_LIQUID'
  | 'FLAMMABLE_SOLID'
  | 'NON_HAZARDOUS'
  | 'ORGANIC_PEROXIDE'
  | 'OXIDIZING'
  | 'RADIOACTIVE'
  | 'TOXIC';

/** 条码编码体系（对应后端 MaterialBarcode.BarcodeTypeEnum） */
export type MaterialBarcodeType = 'EAN13' | 'INTERNAL' | 'OTHER' | 'UPC';

/** 附件文件类型（对应后端 foundation Attachment.FileTypeEnum） */
export type MaterialFileType = 'DOC' | 'IMAGE' | 'OTHER' | 'VIDEO';

/** 物料类型内置兜底字典（与后端 MaterialType 中文 desc 对齐） */
export const MATERIAL_TYPE_OPTIONS: WebOption[] = [
  { code: 'RAW', name: '原料' },
  { code: 'WIP', name: '半成品' },
  { code: 'FG', name: '成品' },
  { code: 'PACK', name: '包材' },
  { code: 'CONSUMABLE', name: '耗材' },
  { code: 'VIRTUAL', name: '虚拟' },
];

/** 危化等级内置兜底字典（与后端 HazardLevel 中文 desc 对齐） */
export const MATERIAL_HAZARD_LEVEL_OPTIONS: WebOption[] = [
  { code: 'NON_HAZARDOUS', name: '非危化品' },
  { code: 'EXPLOSIVE', name: '爆炸品' },
  { code: 'FLAMMABLE_GAS', name: '易燃气体' },
  { code: 'FLAMMABLE_LIQUID', name: '易燃液体' },
  { code: 'FLAMMABLE_SOLID', name: '易燃固体' },
  { code: 'OXIDIZING', name: '氧化剂' },
  { code: 'ORGANIC_PEROXIDE', name: '有机过氧化物' },
  { code: 'TOXIC', name: '毒害品' },
  { code: 'RADIOACTIVE', name: '放射性物品' },
  { code: 'CORROSIVE', name: '腐蚀品' },
];

/** 条码类型内置兜底字典（与后端 BarcodeTypeEnum 中文 desc 对齐） */
export const MATERIAL_BARCODE_TYPE_OPTIONS: WebOption[] = [
  { code: 'EAN13', name: 'EAN-13' },
  { code: 'UPC', name: 'UPC' },
  { code: 'INTERNAL', name: '内部码' },
  { code: 'OTHER', name: '其它' },
];

/** 附件文件类型内置兜底字典（与后端 FileTypeEnum 中文 desc 对齐） */
export const MATERIAL_FILE_TYPE_OPTIONS: WebOption[] = [
  { code: 'IMAGE', name: '图片' },
  { code: 'VIDEO', name: '视频' },
  { code: 'DOC', name: '文档' },
  { code: 'OTHER', name: '其它' },
];

/** 物料条码 */
export interface MaterialBarcodeInput {
  /** 条码行 ID：修改时透传，新增不传 */
  id?: number;
  /** 条码值（租户内跨物料唯一，必填） */
  code: string;
  /** 编码体系（缺省 INTERNAL） */
  type?: MaterialBarcodeType;
  /** 该条码对应的计量单位（基础单位或已配置换算的辅助单位；缺省取基础单位） */
  unitCode?: string;
  /** 是否主条码（每个物料最多一条） */
  isPrimary?: boolean;
}

/** 物料扩展属性取值 */
export interface MaterialAttrValueInput {
  /** 取值行 ID：修改时透传，新增不传 */
  id?: number;
  /** 属性定义 ID */
  attrId: number;
  /** 属性编码（展示用，后端按属性定义回填） */
  attrCode?: string;
  /** 属性名称（展示用，后端按属性定义回填） */
  attrName?: string;
  /** 属性值（业务原文：多选为 JSON 数组文本，日期为 yyyy-MM-dd） */
  attrValue?: string;
}

/** 物料单位换算行（1 fromUnitCode = factor 基础单位） */
export interface MaterialUnitConversionInput {
  /** 换算行 ID：修改时透传，新增不传 */
  id?: number;
  /** 辅助单位编码（目标单位恒为物料基础单位） */
  fromUnitCode: string;
  /** 换算系数（必须大于 0） */
  factor: number;
}

/** 物料附件 */
export interface MaterialAttachmentInput {
  /** 附件行 ID：修改时透传，新增不传 */
  id?: number;
  /** 附件名称 */
  name: string;
  /** 文件类型（缺省 IMAGE） */
  fileType?: MaterialFileType;
  /** 文件访问地址 */
  url: string;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
}

/** MDM 通用变更日志（append-only，needLogs=true 时倒序返回） */
export interface MaterialLogDTO {
  id: number;
  /** 归属对象类型：MATERIAL / SUPPLIER */
  refType?: 'MATERIAL' | 'SUPPLIER';
  /** 归属对象 ID */
  refId?: number;
  /** 变更类型：CREATE / UPDATE */
  action?: string;
  /** 变更摘要（人类可读） */
  summary?: string;
  /** 变更前快照（JSON，创建时为空） */
  oldValue?: string;
  /** 变更后快照（JSON） */
  newValue?: string;
  /** 操作人 */
  creator?: string;
  /** 操作时间 */
  createTime?: string;
}

/** 物料主档实体 */
export interface MaterialDTO extends BaseDTO {
  /** 物料编码（租户内唯一，创建后不可变） */
  code?: string;
  /** 物料名称 */
  name: string;
  /** 规格型号 */
  spec?: string;
  /** 来源编码（如 自产 / 外购，码表未定） */
  source?: string;
  /** 危化等级 */
  hazardLevel?: MaterialHazardLevel;
  /** 长（mm） */
  length?: number;
  /** 宽（mm） */
  width?: number;
  /** 高（mm） */
  height?: number;
  /** 体积（cm³） */
  volume?: number;
  /** 重量（kg，1 个基础单位的净重） */
  weight?: number;
  /** 物料类型 */
  materialType?: MaterialType;
  /** 所属分类 ID */
  categoryId?: number;
  /** 品牌 ID（md_brand.id） */
  brandId?: number;
  /** 品牌名称（后端按 brandId 回填，仅展示） */
  brandName?: string;
  /** 基础计量单位编码（md_unit.code） */
  baseUnitCode?: string;
  /** 保质期（天），空表示不管理 */
  shelfLifeDays?: number;
  /** 是否批次管理 */
  batchManaged?: boolean;
  /** 是否效期管理（为 true 时必须有保质期） */
  expiryManaged?: boolean;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 乐观锁版本号（更新必须回传） */
  version?: number;
  /** 主条码（needPrimaryBarcode=true 时装配） */
  primaryBarcode?: string;
  /** 条码列表 */
  barcodes?: MaterialBarcodeInput[];
  /** 扩展属性取值 */
  attrValues?: MaterialAttrValueInput[];
  /** 单位换算行 */
  unitConversions?: MaterialUnitConversionInput[];
  /** 附件 */
  attachments?: MaterialAttachmentInput[];
  /** 变更日志（needLogs=true 时装配，倒序） */
  logs?: MaterialLogDTO[];
}

/** 物料查询参数 */
export interface MaterialQuery {
  /** 主键 ID（精确匹配） */
  id?: number;
  /** ID 集合 */
  ids?: number[];
  /** 物料编码（精确匹配） */
  code?: string;
  /** 物料编码（模糊匹配） */
  codeLike?: string;
  /** 物料名称（模糊匹配） */
  nameLike?: string;
  /** 物料类型 */
  materialType?: MaterialType;
  /** 所属分类 ID（精确匹配） */
  categoryId?: number;
  /** 品牌 ID（精确匹配） */
  brandId?: number;
  /** 基础计量单位编码 */
  baseUnitCode?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 关键字：同时匹配 code / name / spec */
  keyword?: string;
  /** 按条码精确反查物料 */
  barcode?: string;
  /** 是否装配条码列表 */
  needBarcodes?: boolean;
  /** 是否从已装配条码中解析主条码 */
  needPrimaryBarcode?: boolean;
  /** 是否装配扩展属性取值 */
  needAttrValues?: boolean;
  /** 是否装配单位换算行 */
  needUnitConversions?: boolean;
  /** 是否装配附件 */
  needAttachments?: boolean;
  /** 是否装配变更日志（倒序，最多 10000 条） */
  needLogs?: boolean;
  /** 返回条数上限（列表接口，缺省 200） */
  limitSize?: number;
}

/** 物料分页查询参数 */
export interface MaterialPageQuery extends MaterialQuery, PageParams {
  /** 排序，形如 ['id__DESC']；缺省由后端按 id 倒序 */
  sort?: string[];
}

/** 物料新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MaterialUpsertParams extends BaseUpsertParams {
  /** 物料编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 物料名称（必填） */
  name: string;
  /** 规格型号 */
  spec?: string;
  /** 来源编码 */
  source?: string;
  /** 危化等级（缺省非危化品） */
  hazardLevel?: MaterialHazardLevel;
  /** 长（mm） */
  length?: number;
  /** 宽（mm） */
  width?: number;
  /** 高（mm） */
  height?: number;
  /** 体积（cm³） */
  volume?: number;
  /** 重量（kg） */
  weight?: number;
  /** 物料类型（缺省 FG） */
  materialType?: MaterialType;
  /** 所属分类 ID */
  categoryId?: number;
  /** 品牌 ID */
  brandId?: number;
  /** 基础计量单位编码 */
  baseUnitCode?: string;
  /** 保质期（天） */
  shelfLifeDays?: number;
  /** 是否批次管理 */
  batchManaged?: boolean;
  /** 是否效期管理 */
  expiryManaged?: boolean;
  /** 状态 */
  status?: EnableStatus;
  /** 乐观锁版本号（更新必传） */
  version?: number;
  /** 条码：不传不修改，空数组清空，列表即全量覆盖 */
  barcodes?: MaterialBarcodeInput[];
  /** 扩展属性取值：不传不修改，空数组清空，列表即全量覆盖 */
  attrValues?: MaterialAttrValueInput[];
  /** 单位换算行：不传不修改，空数组清空，列表即全量覆盖 */
  unitConversions?: MaterialUnitConversionInput[];
  /** 附件：不传不修改，空数组清空，列表即全量覆盖 */
  attachments?: MaterialAttachmentInput[];
  /** 需要显式置空的实体属性名，如 ['categoryId', 'brandId', 'shelfLifeDays'] */
  updateNullFields?: string[];
}

/** 物料字典（web-options） */
async function materialWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询物料 */
export async function getMaterialPageApi(params: MaterialPageQuery) {
  return requestClient.post<PageResult<MaterialDTO>>(
    '/mdm/material/page',
    params,
  );
}

/** 物料列表（下拉候选 / 条码反查） */
export async function getMaterialListApi(params?: MaterialQuery) {
  return requestClient.post<MaterialDTO[]>('/mdm/material/list', params ?? {});
}

/**
 * 物料详情
 * @param id 物料 ID
 * @param params 附加装配开关（needLogs / needPrimaryBarcode 等）
 */
export async function getMaterialDetailApi(
  id: number,
  params?: Omit<MaterialQuery, 'id'>,
) {
  return requestClient.post<MaterialDTO>('/mdm/material/detail', {
    id,
    ...params,
  });
}

/** 新增/修改物料（幂等 upsert） */
export async function upsertMaterialApi(params: MaterialUpsertParams) {
  return requestClient.post<{ material: MaterialDTO }>(
    '/mdm/material/upsert',
    params,
  );
}

/** 物料类型下拉选项（web-options 缓存，含内置兜底） */
export function getMaterialTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, materialWebOptionsApi)
    .then((groups) =>
      groups.materialTypes?.length
        ? groups.materialTypes
        : MATERIAL_TYPE_OPTIONS,
    )
    .catch(() => MATERIAL_TYPE_OPTIONS);
}

/** 危化等级下拉选项（web-options 缓存，含内置兜底） */
export function getMaterialHazardLevelOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, materialWebOptionsApi)
    .then((groups) =>
      groups.hazardLevels?.length
        ? groups.hazardLevels
        : MATERIAL_HAZARD_LEVEL_OPTIONS,
    )
    .catch(() => MATERIAL_HAZARD_LEVEL_OPTIONS);
}

/** 条码类型下拉选项（web-options 缓存，含内置兜底） */
export function getMaterialBarcodeTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, materialWebOptionsApi)
    .then((groups) =>
      groups.barcodeTypes?.length
        ? groups.barcodeTypes
        : MATERIAL_BARCODE_TYPE_OPTIONS,
    )
    .catch(() => MATERIAL_BARCODE_TYPE_OPTIONS);
}

/** 物料状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMaterialStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, materialWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/**
 * 属性取值展示文本
 * @description 多选值以 JSON 数组文本落库，展示时解析为「A、B」；解析失败按原值展示
 */
export function formatMaterialAttrValue(value?: null | string): string {
  if (!value) {
    return '-';
  }
  const text = value.trim();
  if (text.startsWith('[')) {
    try {
      const parsed: unknown = JSON.parse(text);
      if (Array.isArray(parsed)) {
        return parsed.length > 0 ? parsed.map(String).join('、') : '-';
      }
    } catch {
      return text;
    }
  }
  return text || '-';
}
