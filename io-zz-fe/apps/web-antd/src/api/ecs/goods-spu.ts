// 商品 SPU（goods_spu）模块接口
// 对接 ecs-server /ecs/goods/spu/**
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

import type { GoodsAttachmentDTO, GoodsAttachmentInput } from './goods-attachment';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/goods/spu/web-options';

/**
 * SPU 上的属性取值（来自 goods_attr_ref，仅展示/回填用）
 * @description attrValue 为实际取值（SELECT/MULTI_SELECT 存选项 code；INPUT 存手工文本）
 */
export interface GoodsSpuAttrValueDTO {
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
 * SPU 下的 SKU 摘要（needSku=true 时返回，按优先级升序）
 * @description 用于 SPU 详情一次拿到全部 SKU，避免再分页查询
 */
export interface GoodsSpuSkuDTO {
  /** 销售 SKU 绑定 ID（goods_spu_sku.id，购物车/订单引用的 skuId） */
  id?: number;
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
  /** 商品类型 */
  type?: 'BENEFIT' | 'PHYSICAL';
  /** 履约方式 */
  deliveryMethods?: string[];
  /** 销售价（元） */
  price?: number;
  /** 市场价（元） */
  marketPrice?: null | number;
  /** 显示顺序 */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/**
 * 商品 SPU 实体
 * @description 标准产品单元：承载分类 / 品牌 / 基础信息，下挂多个 SKU；
 * 分类 / 品牌名称由后端按 ID 冗余回填，前端只读
 */
export interface GoodsSpuDTO extends BaseDTO {
  /** SPU编码（唯一，新增可留空由后端生成） */
  code?: string;
  /** SPU名称（商品标题） */
  name: string;
  /** 所属分类ID */
  categoryId?: null | number;
  /** 所属分类名称（冗余） */
  categoryName?: null | string;
  /** 所属品牌ID */
  brandId?: null | number;
  /** 所属品牌名称（冗余） */
  brandName?: null | string;
  /** 商品主图URL */
  image?: string;
  /** 商品描述 */
  description?: string;
  /** 图文详情（富文本 HTML，商品详情页展示；空串表示清空） */
  detail?: string;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 属性取值（来自 goods_attr_ref，仅展示/回填用） */
  attrs?: GoodsSpuAttrValueDTO[];
  /** 附件（来自 goods_attachment，仅展示用） */
  attachments?: GoodsAttachmentDTO[];
  /** 该 SPU 下的 SKU（needSku=true 时返回） */
  skus?: GoodsSpuSkuDTO[];
}

/** SPU 查询参数（后端 ListReq） */
export interface GoodsSpuQuery {
  /** SPU ID */
  id?: number;
  /** SPU编码（精确匹配） */
  code?: string;
  /** SPU名称（模糊匹配） */
  name?: string;
  /** SPU名称模糊匹配（后端 ListReq 的实际字段为 nameLike） */
  nameLike?: string;
  /** 所属分类ID（精确匹配） */
  categoryId?: number;
  /** 所属品牌ID（精确匹配） */
  brandId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否返回属性取值（goods_attr_ref） */
  needAttrs?: boolean;
  /** 是否返回附件（goods_attachment） */
  needAttachments?: boolean;
  /** 是否返回该 SPU 下的 SKU（goods_spu_sku） */
  needSku?: boolean;
  /** 查询行数上限 */
  limitSize?: number;
}

/** SPU 分页查询参数 */
export interface GoodsSpuPageQuery extends PageParams {
  /** SPU编码（精确匹配） */
  code?: string;
  /** SPU名称（模糊匹配） */
  name?: string;
  /** 所属分类ID（精确匹配） */
  categoryId?: number;
  /** 所属品牌ID（精确匹配） */
  brandId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否返回属性取值（goods_attr_ref） */
  needAttrs?: boolean;
  /** 是否返回附件（goods_attachment） */
  needAttachments?: boolean;
  /** 是否返回该 SPU 下的 SKU（goods_spu_sku） */
  needSku?: boolean;
}

/**
 * SPU 新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * code 新增可留空由后端生成；分类/品牌只传 ID，名称由后端冗余回填。
 */
export interface GoodsSpuUpsertParams extends BaseUpsertParams {
  /** SPU编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** SPU名称（必填） */
  name: string;
  /** 所属分类ID（不传表示未关联） */
  categoryId?: number;
  /** 所属品牌ID（不传表示未关联） */
  brandId?: number;
  /** 商品主图URL */
  image?: string;
  /** 商品描述 */
  description?: string;
  /** 图文详情（富文本 HTML，商品详情页展示；空串表示清空） */
  detail?: string;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 属性取值（SPU 维度，存于 goods_attr_ref；不传表示不修改，传空数组表示清空） */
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
  /** 附件（直接归属该 SPU，存于 goods_attachment；后端按所属对象设置 refType/refId） */
  attachments?: GoodsAttachmentInput[];
  /**
   * 销售 SKU 绑定：不传表示不修改，传空数组表示清空该 SPU 的全部绑定。
   * mdSkuId 来自 MDM；销售价 / 履约策略在 ECS 独立维护。
   */
  skus?: {
    /** 已有绑定 ID（新增不传） */
    id?: number;
    /** MDM SKU ID（md_sku.id） */
    mdSkuId: number;
    price?: number;
    marketPrice?: number;
    priority?: number;
    status?: EnableStatus;
    type?: 'BENEFIT' | 'PHYSICAL';
    deliveryMethods?: string[];
    deliverCode?: string;
    attrs?: {
      attrId: number;
      attrCode?: string;
      attrName?: string;
      attrValue?: string;
    }[];
    attachments?: GoodsAttachmentInput[];
  }[];
}

/** SPU 字典（web-options） */
async function goodsSpuWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 SPU */
export async function getGoodsSpuPageApi(params: GoodsSpuPageQuery) {
  return requestClient.post<PageResult<GoodsSpuDTO>>('/ecs/goods/spu/page', params);
}

/** SPU 列表（用于下拉选项等） */
export async function getGoodsSpuListApi(params?: GoodsSpuQuery) {
  return requestClient.post<GoodsSpuDTO[]>('/ecs/goods/spu/list', params ?? {});
}

/** SPU 详情内嵌数据查询开关（默认全开：属性取值、附件、SKU） */
export interface GoodsSpuDetailOptions {
  /** 是否返回属性取值（goods_attr_ref） */
  needAttrs?: boolean;
  /** 是否返回附件（goods_attachment） */
  needAttachments?: boolean;
  /** 是否返回该 SPU 下的 SKU（goods_spu_sku） */
  needSku?: boolean;
}

/** SPU 详情（默认回填属性取值、附件、SKU，可按需关闭） */
export async function getGoodsSpuDetailApi(
  id: number,
  options?: GoodsSpuDetailOptions,
) {
  return requestClient.post<GoodsSpuDTO>('/ecs/goods/spu/detail', {
    id,
    needAttrs: options?.needAttrs ?? true,
    needAttachments: options?.needAttachments ?? true,
    needSku: options?.needSku ?? true,
  });
}

/** 新增/修改 SPU（幂等 upsert） */
export async function upsertGoodsSpuApi(params: GoodsSpuUpsertParams) {
  return requestClient.post<{ spu: GoodsSpuDTO }>('/ecs/goods/spu/upsert', params);
}

/** SPU 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getGoodsSpuStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsSpuWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
