// 会员收货地址模块接口
// 对接 ecs-server /member/address/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 特性位（默认地址）为增量语义：enabledFeatures 在原有基础上置位、disabledFeatures 清位；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）。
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
const OPTIONS_PATH = '/ecs/member/address/web-options';

/** 地址特性位（对应后端 MemberAddress.Feature，BitMask） */
export type MemberAddressFeature = 'DEFAULT';

/** 会员收货地址实体 */
export interface MemberAddressDTO extends BaseDTO {
  /** 会员ID */
  memberId?: number;
  /** 收货人 */
  receiverName?: string;
  /** 收货电话（加密存储，列表/详情展示为明文） */
  receiverPhone?: string;
  /** 省 */
  province?: string;
  /** 省编码（region.code，来自 /region） */
  provinceCode?: string;
  /** 市 */
  city?: string;
  /** 市编码（region.code，来自 /region） */
  cityCode?: string;
  /** 区/县 */
  district?: string;
  /** 区/县编码（region.code，来自 /region） */
  districtCode?: string;
  /** 镇/乡/街道（选填） */
  town?: string;
  /** 镇编码（region.code，选填） */
  townCode?: string;
  /** 详细地址 */
  detail?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 特性位展开（默认地址） */
  features?: MemberAddressFeature[];
}

/** 会员收货地址分页查询参数 */
export interface MemberAddressPageQuery extends PageParams {
  /** 会员ID */
  memberId?: number;
  /** 收货人（精确匹配） */
  receiverName?: string;
  /** 状态 */
  status?: EnableStatus;
}

/** 会员收货地址列表查询参数（不分页，后端默认 limit 200） */
export interface MemberAddressListQuery {
  /** 批量ID */
  ids?: number[];
  /** 会员ID */
  memberId?: number;
  /** 收货人（精确匹配） */
  receiverName?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 会员收货地址新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MemberAddressUpsertParams extends BaseUpsertParams {
  memberId: number;
  receiverName: string;
  receiverPhone: string;
  province?: string;
  provinceCode?: string;
  city?: string;
  cityCode?: string;
  district?: string;
  districtCode?: string;
  town?: string;
  townCode?: string;
  detail?: string;
  status?: EnableStatus;
  /** 需要置位的特性位（默认地址，设置时自动清掉该会员其它地址的默认位） */
  enabledFeatures?: MemberAddressFeature[];
  /** 需要清位的特性位 */
  disabledFeatures?: MemberAddressFeature[];
}

/** 会员收货地址字典（web-options） */
async function memberAddressWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberAddressPageApi(params: MemberAddressPageQuery) {
  return requestClient.post<PageResult<MemberAddressDTO>>(
    '/ecs/member/address/page',
    params,
  );
}

/** 列表查询（不分页，用于反查） */
export async function getMemberAddressListApi(params: MemberAddressListQuery) {
  return requestClient.post<MemberAddressDTO[]>(
    '/ecs/member/address/list',
    params,
  );
}

/** 详情 */
export async function getMemberAddressDetailApi(id: number) {
  return requestClient.post<MemberAddressDTO>('/ecs/member/address/detail', {
    id,
  });
}

/** 新增/修改（幂等 upsert） */
export async function upsertMemberAddressApi(
  params: MemberAddressUpsertParams,
) {
  return requestClient.post<{ address: MemberAddressDTO }>(
    '/ecs/member/address/upsert',
    params,
  );
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMemberAddressStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberAddressWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 特性位下拉选项 */
export function getMemberAddressFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberAddressWebOptionsApi)
    .then((groups) => groups.features ?? [])
    .catch(() => []);
}
