/**
 * 用户协议模块接口
 * @description 对接 iam-server /agreement/** 与 /agreement-sign-record/**：
 * - 全部 POST + JSON body；upsert 幂等（带 id 更新、不带新增）
 * - 协议按版本维护：code + version 唯一，历史版本不覆盖；scene 为空表示全场景通用
 * - 特性位 features（强制签署 / 要求登录）由后端 feature 位解析，保存时用
 *   enabledFeatures / disabledFeatures 做增量开关（基于库中旧值叠加）
 * - appIds 为全量覆盖语义，空数组表示适用于全部应用
 * - 签署记录为 append-only 只读列表，签署时间取 createTime
 */
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/** web-options 缓存路径 */
const AGREEMENT_OPTIONS_PATH = '/iam/agreement/web-options';

/** 适用场景（对应后端 Agreement.Scene） */
export type AgreementScene = 'LOGIN' | 'REGISTER';

/** 协议特性位（对应后端 Agreement.Feature） */
export type AgreementFeature = 'FORCE_SIGN' | 'REQUIRE_LOGIN';

/** 场景内置兜底字典 */
export const AGREEMENT_SCENE_OPTIONS: WebOption[] = [
  { code: 'LOGIN', name: '登录' },
  { code: 'REGISTER', name: '注册' },
];

/** 特性内置兜底字典 */
export const AGREEMENT_FEATURE_OPTIONS: WebOption[] = [
  { code: 'FORCE_SIGN', name: '强制签署' },
  { code: 'REQUIRE_LOGIN', name: '要求登录' },
];

/** 用户协议实体 */
export interface AgreementDTO extends BaseDTO {
  /** 协议编码：同一类协议的多版本共用 */
  code: string;
  /** 协议名称 */
  name: string;
  /** 协议内容（富文本 HTML） */
  content?: string;
  /** 协议版本，如 1.0.0 */
  version: string;
  /** 适用场景；为空表示全场景通用 */
  scene?: AgreementScene | null;
  /** 适用应用 ID 列表；为空表示全部应用 */
  appIds?: null | number[];
  /** 状态 */
  status?: EnableStatus;
  /** 已启用的特性集合（后端由 feature 位解析，只读） */
  features?: AgreementFeature[];
}

/** 协议分页 / 列表查询参数 */
export interface AgreementPageQuery extends PageParams {
  /** 协议编码（精确匹配） */
  code?: string;
  /** 协议名称（模糊匹配） */
  nameLike?: string;
  /** 版本（精确匹配） */
  version?: string;
  /** 按场景过滤：命中该场景或全场景通用的协议 */
  scene?: AgreementScene;
  /** 按适用应用过滤：命中该应用或未限定应用的协议 */
  appId?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 需全部命中的特性位 */
  enableFeatures?: AgreementFeature[];
  /** 需全部未命中的特性位 */
  excludeFeatures?: AgreementFeature[];
}

/** 协议新增/修改参数（仅业务字段 + 可选 id） */
export interface AgreementUpsertParams extends BaseUpsertParams {
  code: string;
  name: string;
  content: string;
  version: string;
  /** 不传表示全场景通用；编辑态不允许修改 */
  scene?: AgreementScene;
  /** 全量覆盖；空数组表示适用于全部应用 */
  appIds?: number[];
  status: EnableStatus;
  /** 需要开启的特性（相对库中旧值） */
  enabledFeatures?: AgreementFeature[];
  /** 需要关闭的特性（相对库中旧值） */
  disabledFeatures?: AgreementFeature[];
}

/** 用户协议签署记录（append-only） */
export interface AgreementSignRecordDTO extends BaseDTO {
  /** 协议 ID（指向具体版本记录） */
  agreementId: number;
  /** 签署用户 ID；匿名签署为 null */
  userId?: null | number;
  /** 签署用户名（冗余快照） */
  accountName?: string;
  /** 签署 IP */
  signIp?: string;
  /** 签署平台 */
  signOs?: string;
  /** 客户端版本 */
  signVersion?: string;
  /** 设备指纹 */
  signFingerprint?: string;
}

/** 签署记录分页查询参数 */
export interface AgreementSignRecordPageQuery extends PageParams {
  /** 协议 ID（精确匹配） */
  agreementId?: number;
  /** 签署用户 ID（精确匹配） */
  userId?: number;
  /** 签署用户名（精确匹配） */
  accountName?: string;
}

/** 面向用户端：按应用编码 + 场景查询当前生效协议（可匿名访问） */
export interface AgreementPublishedQuery {
  /** 应用编码，匿名访问时必填；同时用于解析租户与协议适用范围 */
  appCode: string;
  /** 登录 / 注册场景；命中该场景或全场景通用的协议 */
  scene: AgreementScene;
  /** 只看某一类协议（可选） */
  code?: string;
}

/** 字典原始数据 */
async function agreementWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(AGREEMENT_OPTIONS_PATH);
}

/** 协议分页 */
export async function getAgreementPageApi(params: AgreementPageQuery) {
  return requestClient.post<PageResult<AgreementDTO>>('/iam/agreement/page', params);
}

/** 协议列表（无分页，供下拉候选使用） */
export async function getAgreementListApi(params: AgreementPageQuery = {}) {
  return requestClient.post<AgreementDTO[]>('/iam/agreement/list', params);
}

/** 协议详情 */
export async function getAgreementDetailApi(id: number) {
  return requestClient.post<AgreementDTO>('/iam/agreement/detail', { id });
}

/** 协议新增/修改（幂等 upsert） */
export async function upsertAgreementApi(params: AgreementUpsertParams) {
  return requestClient.post<{ agreement: AgreementDTO }>(
    '/iam/agreement/upsert',
    params,
  );
}

/**
 * 当前生效协议（用户端，允许匿名）
 * @description 按 appCode + scene 过滤，仅返回启用协议且同一 code 只给最新版本；
 * 匿名时会排除开启「要求登录」特性的协议。
 */
export function getPublishedAgreementsApi(params: AgreementPublishedQuery) {
  return requestClient.post<AgreementDTO[]>('/iam/agreement/published', params);
}

/** 签署记录分页 */
export async function getAgreementSignRecordPageApi(
  params: AgreementSignRecordPageQuery,
) {
  return requestClient.post<PageResult<AgreementSignRecordDTO>>(
    '/iam/agreement-sign-record/page',
    params,
  );
}

/** 签署记录详情 */
export async function getAgreementSignRecordDetailApi(id: number) {
  return requestClient.post<AgreementSignRecordDTO>(
    '/iam/agreement-sign-record/detail',
    { id },
  );
}

/** 场景下拉选项 */
export function getAgreementSceneOptions(): Promise<WebOption[]> {
  return cachedWebOptions(AGREEMENT_OPTIONS_PATH, agreementWebOptionsApi)
    .then((groups) =>
      groups.scenes?.length ? groups.scenes : AGREEMENT_SCENE_OPTIONS,
    )
    .catch(() => AGREEMENT_SCENE_OPTIONS);
}

/** 特性下拉选项 */
export function getAgreementFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(AGREEMENT_OPTIONS_PATH, agreementWebOptionsApi)
    .then((groups) =>
      groups.features?.length ? groups.features : AGREEMENT_FEATURE_OPTIONS,
    )
    .catch(() => AGREEMENT_FEATURE_OPTIONS);
}

/** 状态下拉选项 */
export function getAgreementStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(AGREEMENT_OPTIONS_PATH, agreementWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
