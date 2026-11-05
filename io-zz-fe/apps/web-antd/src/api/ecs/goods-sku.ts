// 商品 SKU（goods_sku）模块接口
// 对接 ecs-server /ecs/goods/sku/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）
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

import type {
  GoodsAttachmentDTO,
  GoodsAttachmentInput,
} from './goods-attachment';

import type { OrderDeliveryType, OrderItemType } from './order';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/goods/sku/web-options';

/**
 * SKU 上的销售属性取值（来自 goods_attr_ref，仅展示/回填用）
 * @description attrValue 为实际取值（SELECT/MULTI_SELECT 存选项 code；INPUT 存手工文本）
 */
export interface GoodsSkuAttrValueDTO {
  /** 属性ID（goods_attr.id） */
  attrId?: number;
  /** 属性编码（冗余） */
  attrCode?: string;
  /** 属性名称（冗余） */
  attrName?: string;
  /** 属性值 */
  attrValue?: string;
}

/**
 * 商品 SKU 实体
 * @description 按销售属性组合出的具体可售变体，归属一个 SPU；分类/品牌信息从 SPU 冗余。
 * 销售属性取值不落本表，统一存于 goods_attr_ref（ref_type='SKU'），通过 attrs 回填
 */
export interface GoodsSkuDTO extends BaseDTO {
  /** SKU编码（唯一，新增可留空由后端生成） */
  code?: string;
  /** SKU名称（含规格，如 iPhone15 黑色 256G） */
  name: string;
  /** 商品类型：PHYSICAL 实物 / VIRTUAL 虚拟 */
  type?: OrderItemType;
  /** 支持的履约方式（JSON 数组，存 DeliveryType 编码；空表示按商品类型缺省） */
  deliveryMethods?: OrderDeliveryType[];
  /** 所属SPU ID */
  spuId?: number;
  /** 所属SPU名称（冗余） */
  spuName?: null | string;
  /** 所属分类ID（冗余SPU） */
  categoryId?: null | number;
  /** 所属分类名称（冗余） */
  categoryName?: null | string;
  /** 所属品牌ID（冗余SPU） */
  brandId?: null | number;
  /** 所属品牌名称（冗余） */
  brandName?: null | string;
  /** SKU图片URL */
  image?: string;
  /** 销售价（元） */
  price?: number;
  /** 市场价（元，划线价） */
  marketPrice?: null | number;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 销售属性取值（来自 goods_attr_ref，仅展示/回填用） */
  attrs?: GoodsSkuAttrValueDTO[];
  /** 附件（来自 goods_attachment，仅展示用） */
  attachments?: GoodsAttachmentDTO[];
}

/** SKU 查询参数（后端 ListReq） */
export interface GoodsSkuQuery {
  /** SKU ID */
  id?: number;
  /** SKU编码（精确匹配） */
  code?: string;
  /** SKU名称（模糊匹配） */
  name?: string;
  /** 所属SPU ID（精确匹配） */
  spuId?: number;
  /** 所属分类ID（精确匹配） */
  categoryId?: number;
  /** 所属品牌ID（精确匹配） */
  brandId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否返回销售属性取值（goods_attr_ref） */
  needAttrs?: boolean;
  /** 是否返回附件（goods_attachment） */
  needAttachments?: boolean;
  /** 查询行数上限 */
  limitSize?: number;
}

/** SKU 分页查询参数 */
export interface GoodsSkuPageQuery extends PageParams {
  /** SKU编码（精确匹配） */
  code?: string;
  /** SKU名称（模糊匹配） */
  name?: string;
  /** 所属SPU ID（精确匹配） */
  spuId?: number;
  /** 所属分类ID（精确匹配） */
  categoryId?: number;
  /** 所属品牌ID（精确匹配） */
  brandId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否返回销售属性取值（goods_attr_ref） */
  needAttrs?: boolean;
  /** 是否返回附件（goods_attachment） */
  needAttachments?: boolean;
}

/**
 * SKU 新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * spuId 必填（归属 SPU）；attrs 为销售属性取值（SKU 维度，存于 goods_attr_ref）。
 * deliveryMethods 传空数组表示清空声明（按商品类型缺省），不传表示不修改。
 */
export interface GoodsSkuUpsertParams extends BaseUpsertParams {
  /** SKU编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** SKU名称（必填） */
  name: string;
  /** 所属SPU ID（必填） */
  spuId: number;
  /** SKU图片URL */
  image?: string;
  /** 销售价（元） */
  price?: number;
  /** 市场价（元，划线价） */
  marketPrice?: number;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 商品类型：PHYSICAL 实物 / VIRTUAL 虚拟（新增缺省 PHYSICAL，虚拟商品下单恒虚拟发货） */
  type?: OrderItemType;
  /** 支持的履约方式（空数组=不声明、按商品类型缺省；不传=不修改；实物行不允许 VIRTUAL） */
  deliveryMethods?: OrderDeliveryType[];
  /** 销售属性取值（SKU 维度，存于 goods_attr_ref） */
  attrs?: {
    /** 属性ID（goods_attr.id） */
    attrId: number;
    /** 属性编码 */
    attrCode?: string;
    /** 属性名称 */
    attrName?: string;
    /** 属性值 */
    attrValue?: string;
  }[];
  /** 附件（直接归属该 SKU，存于 goods_attachment；后端按所属对象设置 refType/refId） */
  attachments?: GoodsAttachmentInput[];
}

/** SKU 字典（web-options） */
async function goodsSkuWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 SKU */
export async function getGoodsSkuPageApi(params: GoodsSkuPageQuery) {
  return requestClient.post<PageResult<GoodsSkuDTO>>(
    '/ecs/goods/sku/page',
    params,
  );
}

/** SKU 列表（用于下拉选项等） */
export async function getGoodsSkuListApi(params?: GoodsSkuQuery) {
  return requestClient.post<GoodsSkuDTO[]>('/ecs/goods/sku/list', params ?? {});
}

/** SKU 详情（needAttrs=true 时回填销售属性取值，needAttachments=true 时回填附件） */
export async function getGoodsSkuDetailApi(id: number) {
  return requestClient.post<GoodsSkuDTO>('/ecs/goods/sku/detail', {
    id,
    needAttrs: true,
    needAttachments: true,
  });
}

/** 新增/修改 SKU（幂等 upsert，含销售属性覆盖） */
export async function upsertGoodsSkuApi(params: GoodsSkuUpsertParams) {
  return requestClient.post<{ sku: GoodsSkuDTO }>(
    '/ecs/goods/sku/upsert',
    params,
  );
}

/** SKU 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getGoodsSkuStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsSkuWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 商品类型兜底字典（对齐后端 Sku.ProductType） */
export const GOODS_SKU_TYPE_OPTIONS: WebOption[] = [
  { code: 'PHYSICAL', name: '实物商品' },
  { code: 'VIRTUAL', name: '虚拟商品' },
];

/** 履约方式兜底字典（对齐后端 Sku.DeliveryType） */
export const GOODS_SKU_DELIVERY_TYPE_OPTIONS: WebOption[] = [
  { code: 'EXPRESS', name: '快递发货' },
  { code: 'PICKUP', name: '门店自提' },
  { code: 'VERIFY', name: '到店核销' },
  { code: 'VIRTUAL', name: '虚拟发货' },
];

/** 商品类型下拉选项（web-options 缓存，字典缺失或请求失败回退内置字典） */
export function getGoodsSkuTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsSkuWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : GOODS_SKU_TYPE_OPTIONS,
    )
    .catch(() => GOODS_SKU_TYPE_OPTIONS);
}

/** 履约方式下拉选项（web-options 缓存，字典缺失或请求失败回退内置字典） */
export function getGoodsSkuDeliveryTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsSkuWebOptionsApi)
    .then((groups) =>
      groups.deliveryTypes?.length
        ? groups.deliveryTypes
        : GOODS_SKU_DELIVERY_TYPE_OPTIONS,
    )
    .catch(() => GOODS_SKU_DELIVERY_TYPE_OPTIONS);
}

/**
 * 商品类型 → 可用履约方式（对齐后端 Sku.ProductType.availableDeliveryTypes）。
 * 仅作为 web-options 未下发 / 请求失败时的兜底；运行时以 types[].ext 为准。
 */
export const GOODS_SKU_TYPE_DELIVERY_TYPES: Record<
  OrderItemType,
  OrderDeliveryType[]
> = {
  PHYSICAL: ['EXPRESS', 'PICKUP', 'VERIFY'],
  VIRTUAL: ['VIRTUAL'],
};

/**
 * 取某商品类型可用的履约方式（按缺省优先级排序）。
 * 优先读 web-options 的 types[].ext.availableDeliveryTypes，缺失时回退内置映射。
 */
export function getAvailableDeliveryTypesByType(
  type: OrderItemType | undefined,
  typeOptions: WebOption[] = [],
): OrderDeliveryType[] {
  const key = type ?? 'PHYSICAL';
  const codes = typeOptions.find((item) => item.code === key)?.ext
    ?.availableDeliveryTypes;
  return Array.isArray(codes) && codes.length > 0
    ? (codes as OrderDeliveryType[])
    : GOODS_SKU_TYPE_DELIVERY_TYPES[key];
}
