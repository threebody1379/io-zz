// SPU 销售 SKU 绑定（goods_spu_sku）的前端类型与派生查询
// 绑定只在 /ecs/goods/spu/upsert 的 skus 中维护；查询统一从 /ecs/goods/spu/detail 的 skus 取，无独立 Controller
// SKU 身份来自 MDM（md_sku.id），mdSkuCode/mdSkuName 等为绑定时快照，销售价 price 为电商自有口径
import type {
  BaseDTO,
  EnableStatus,
  WebOption,
} from '../common';

import type { OrderDeliveryType, OrderItemType } from './order';

import { getGoodsSpuDetailApi } from './goods-spu';

/** 销售属性取值（来自 goods_attr_ref，ref_type=SPU_SKU） */
export interface GoodsSkuAttrValueDTO {
  attrId?: number;
  attrCode?: string;
  attrName?: string;
  attrValue?: string;
}

/** SPU 下绑定的销售 SKU（用于下单页选择、购物车概要） */
export interface GoodsSkuDTO extends BaseDTO {
  /** 所属 SPU ID */
  spuId?: number;
  /** MDM SKU 身份（md_sku.id） */
  mdSkuId?: number;
  /** MDM SKU 编码快照 */
  mdSkuCode?: string;
  /** MDM SKU 名称快照 */
  mdSkuName?: string;
  /** MDM SKU 规格快照 */
  mdSkuSpec?: null | string;
  /** MDM SKU 主图快照 */
  mdSkuImage?: null | string;
  /** 商品类型：PHYSICAL 实物 / BENEFIT 权益商品 */
  type?: OrderItemType;
  /** 可用履约方式 */
  deliveryMethods?: OrderDeliveryType[];
  /** 交付物业务编码 */
  deliverCode?: string;
  /** 销售价（元） */
  price?: number;
  /** 市场价（元，划线价） */
  marketPrice?: null | number;
  /** 显示顺序 */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 销售属性取值 */
  attrs?: GoodsSkuAttrValueDTO[];
  /** 附件 */
  attachments?: unknown[];
}

/** 销售 SKU 查询参数（下单页按 spuId 取候选） */
export interface GoodsSkuQuery {
  id?: number;
  ids?: number[];
  spuId?: number;
  mdSkuId?: number;
  status?: EnableStatus;
  limitSize?: number;
}

/**
 * 取某 SPU 下的销售 SKU。
 * 独立 SKU 接口已取消，复用 SPU 详情（needSku=true）返回的内嵌 skus。
 */
export async function getGoodsSkuListApi(params?: GoodsSkuQuery): Promise<GoodsSkuDTO[]> {
  if (!params?.spuId) {
    return [];
  }
  const detail = await getGoodsSpuDetailApi(params.spuId, {
    needSku: true,
    needAttrs: false,
    needAttachments: false,
  });
  let list = (detail.skus ?? []) as GoodsSkuDTO[];
  if (params.status) {
    list = list.filter((sku) => sku.status === params.status);
  }
  if (params.ids?.length) {
    const ids = new Set(params.ids);
    list = list.filter((sku) => sku.id !== undefined && ids.has(sku.id));
  }
  return list.slice(0, params.limitSize ?? 200);
}

export const GOODS_SKU_TYPE_OPTIONS: WebOption[] = [
  { code: 'PHYSICAL', name: '实物商品' },
  { code: 'BENEFIT', name: '权益商品' },
];

export const GOODS_SKU_DELIVERY_TYPE_OPTIONS: WebOption[] = [
  { code: 'EXPRESS', name: '快递发货' },
  { code: 'PICKUP', name: '门店自提' },
  { code: 'VERIFY', name: '到店核销' },
  { code: 'VIRTUAL', name: '虚拟发货' },
];

/** 商品类型 → 可用履约方式（对齐后端 SpuSku.ProductType） */
export const GOODS_SKU_TYPE_DELIVERY_TYPES: Record<
  OrderItemType,
  OrderDeliveryType[]
> = {
  PHYSICAL: ['EXPRESS', 'PICKUP', 'VERIFY'],
  BENEFIT: ['VIRTUAL'],
  VIRTUAL: ['VIRTUAL'],
};

/** 优先读 web-options 的 types[].ext.availableDeliveryTypes，缺失时回退内置映射 */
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
