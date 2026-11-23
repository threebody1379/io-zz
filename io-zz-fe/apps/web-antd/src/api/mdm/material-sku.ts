// SKU 主数据模块接口
// 对接 mdm-server /sku/**（网关前缀 /mdm，服务内路径 /sku/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 审计字段与操作人不传，由后端从登录上下文注入。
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
import { MATERIAL_TYPE_OPTIONS } from './material';
import type { MaterialType } from './material';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/mdm/sku/web-options';

/** 履约方式（对应后端 Sku.DeliveryType） */
export type SkuDeliveryMethod = 'EXPRESS' | 'PICKUP' | 'VERIFY' | 'VIRTUAL';

/** 履约方式兜底字典（与后端 DeliveryType 中文 desc 对齐） */
export const SKU_DELIVERY_METHOD_OPTIONS: WebOption[] = [
  { code: 'EXPRESS', name: '快递发货' },
  { code: 'PICKUP', name: '门店自提' },
  { code: 'VERIFY', name: '到店核销' },
  { code: 'VIRTUAL', name: '虚拟发货' },
];

/** SKU 附件文件类型（对应后端 foundation Attachment.FileTypeEnum） */
export type SkuFileType = 'DOC' | 'IMAGE' | 'OTHER' | 'VIDEO';

/** SKU 附件文件类型兜底字典（与后端枚举 desc 对齐） */
export const SKU_FILE_TYPE_OPTIONS: WebOption[] = [
  { code: 'IMAGE', name: '图片' },
  { code: 'VIDEO', name: '视频' },
  { code: 'DOC', name: '文档' },
  { code: 'OTHER', name: '其它' },
];

/** SKU 附件（复用 md_attachment，ref_type = SKU） */
export interface SkuAttachmentInput {
  /** 附件行 ID：修改时透传，新增不传 */
  id?: number;
  /** 附件名称 */
  name: string;
  /** 文件类型（缺省 IMAGE） */
  fileType?: SkuFileType;
  /** 文件访问地址 */
  url: string;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
}

/** SKU 扩展属性值输入（全量覆盖；不传 attrValues 表示不修改） */
export interface SkuAttrValueInput {
  /** 已有取值行 ID（编辑时回传，新增不传） */
  id?: number;
  /** 属性定义 ID（md_attr.id，type = SKU） */
  attrId: number;
  /** 属性编码/名称（后端回填，仅展示；提交时可省略） */
  attrCode?: string;
  attrName?: string;
  /** 业务原文：SELECT 存 value，MULTI_SELECT 存 JSON 数组，NUMBER/DATE 存格式化文本 */
  attrValue: string;
}

/** SKU 主档（一个物料可关联多个 SKU） */
export interface SkuDTO extends BaseDTO {
  /** SKU 编码（租户内唯一，创建后不可变，新增可留空由发号器生成） */
  code?: string;
  /** SKU 名称 */
  name: string;
  /** 所属物料 ID（必填） */
  materialId: number;
  /** 所属物料编码（后端按 materialId 批量回填，仅展示） */
  materialCode?: string;
  /** 所属物料名称（后端按 materialId 批量回填，仅展示） */
  materialName?: string;
  /** 所属物料规格（后端按 materialId 批量回填，仅展示） */
  materialSpec?: string;
  /** 物料类型（冗余自物料，后端维护，前端只读） */
  materialType?: MaterialType;
  /** SKU 分类 ID（md_category.id，type = SKU） */
  categoryId?: number;
  /** SKU 分类名称（后端批量回填，仅展示） */
  categoryName?: string;
  /** 品牌 ID（md_brand.id） */
  brandId?: number;
  /** 品牌名称（后端按 brandId 批量回填，仅展示） */
  brandName?: string;
  /** 推荐售价（元，静态参考价，非实时成交价） */
  price?: number;
  /** 主图 URL */
  image?: string;
  /** 扩展属性取值（needAttrValues 为 true 时返回） */
  attrValues?: SkuAttrValueInput[];
  /** 附件（needAttachments 为 true 时返回） */
  attachments?: SkuAttachmentInput[];
  /** 销售规格 */
  spec?: string;
  /** SKU 条码（租户内可空唯一） */
  barcode?: string;
  /** 支持的履约方式（后端按物料类型生成/校验） */
  deliveryMethods?: SkuDeliveryMethod[];
  /** 虚拟交付物业务编码，仅虚拟物料的 SKU 可填 */
  deliverCode?: string;
  /** 备注 */
  remark?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 乐观锁版本号：更新必须回传 */
  version?: number;
}

/** SKU 查询参数 */
export interface SkuQuery {
  /** 主键 ID（精确匹配） */
  id?: number;
  /** ID 集合 */
  ids?: number[];
  /** SKU 编码（精确匹配） */
  code?: string;
  /** SKU 编码（模糊匹配） */
  codeLike?: string;
  /** SKU 名称（模糊匹配） */
  nameLike?: string;
  /** 所属物料 ID（精确匹配，按物料查其全部 SKU） */
  materialId?: number;
  /** 物料类型（精确匹配，命中 SKU 冗余列） */
  materialType?: MaterialType;
  /** SKU 分类 ID（精确匹配，不含下级） */
  categoryId?: number;
  /** 品牌 ID（精确匹配） */
  brandId?: number;
  /** 按属性值反查 SKU：须与 attrId 搭配 */
  attrId?: number;
  attrValue?: string;
  /** 详情/编辑时是否装配扩展属性值 */
  needAttrValues?: boolean;
  /** 详情/编辑时是否装配附件 */
  needAttachments?: boolean;
  /** SKU 条码（精确匹配） */
  barcode?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 关键字：同时匹配 code / name / spec */
  keyword?: string;
  /** 列表返回条数上限（缺省 200） */
  limitSize?: number;
}

/** SKU 分页查询参数 */
export interface SkuPageQuery extends SkuQuery, PageParams {
  /** 排序，形如 ['id__DESC']；缺省由后端按 id 倒序 */
  sort?: string[];
}

/** SKU 新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface SkuUpsertParams extends BaseUpsertParams {
  /** SKU 编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** SKU 名称（必填） */
  name: string;
  /** 所属物料 ID（必填，物料须为启用状态） */
  materialId: number;
  /** SKU 分类 ID（md_category.id，type = SKU，可为空） */
  categoryId?: number;
  /** 品牌 ID（md_brand.id，可为空） */
  brandId?: number;
  /** 推荐售价（元，静态参考价，非实时成交价） */
  price?: number;
  /** 主图 URL */
  image?: string;
  /** 扩展属性取值：不传不改、空数组清空、传值全量覆盖 */
  attrValues?: SkuAttrValueInput[];
  /** 附件：不传不改、空数组清空、传值全量覆盖 */
  attachments?: SkuAttachmentInput[];
  /** 销售规格 */
  spec?: string;
  /** SKU 条码（租户内可空唯一） */
  barcode?: string;
  /** 支持的履约方式：不传按物料类型填缺省，传值须为缺省集合的非空子集 */
  deliveryMethods?: SkuDeliveryMethod[];
  /** 虚拟交付物业务编码：仅虚拟物料的 SKU 可填 */
  deliverCode?: string;
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 乐观锁版本号：更新必传（列表/详情返回值） */
  version?: number;
  /** 需要显式置空的实体属性名，如 ['categoryId', 'brandId', 'spec', 'barcode', 'remark'] */
  updateNullFields?: string[];
}

/** web-options 字典 */
async function skuWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 SKU */
export async function getSkuPageApi(params: SkuPageQuery) {
  return requestClient.post<PageResult<SkuDTO>>('/mdm/sku/page', params);
}

/** SKU 列表（下拉候选 / 按物料查关联 SKU） */
export async function getSkuListApi(params?: SkuQuery) {
  return requestClient.post<SkuDTO[]>('/mdm/sku/list', params ?? {});
}

/** SKU 详情 */
export async function getSkuDetailApi(id: number, params?: Omit<SkuQuery, 'id'>) {
  return requestClient.post<SkuDTO>('/mdm/sku/detail', { id, ...params });
}

/** 新增/修改 SKU（幂等 upsert） */
export async function upsertSkuApi(params: SkuUpsertParams) {
  return requestClient.post<{ sku: SkuDTO }>('/mdm/sku/upsert', params);
}

/** 状态下拉选项（web-options 缓存，含内置兜底） */
export function getSkuStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, skuWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 物料类型下拉选项（只读展示，与物料主档同字典） */
export function getSkuMaterialTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, skuWebOptionsApi)
    .then((groups) =>
      groups.materialTypes?.length ? groups.materialTypes : MATERIAL_TYPE_OPTIONS,
    )
    .catch(() => MATERIAL_TYPE_OPTIONS);
}

/** 履约方式下拉选项（web-options 缓存，含内置兜底） */
export function getSkuDeliveryMethodOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, skuWebOptionsApi)
    .then((groups) =>
      groups.deliveryMethods?.length ? groups.deliveryMethods : SKU_DELIVERY_METHOD_OPTIONS,
    )
    .catch(() => SKU_DELIVERY_METHOD_OPTIONS);
}

/** 多选属性值（JSON 数组文本）转为可读文本 */
export function formatSkuAttrValue(value?: string): string {
  if (!value) return '-';
  try {
    const parsed: unknown = JSON.parse(value);
    if (Array.isArray(parsed)) return parsed.map(String).join('、');
  } catch {
    // 非 JSON 文本按原值展示
  }
  return value;
}
