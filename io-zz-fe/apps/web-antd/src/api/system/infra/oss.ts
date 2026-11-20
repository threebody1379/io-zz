import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';
import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 对象存储（OSS）模块接口
 * @description 对接 infra-server /oss/**（基础设施域，代理前缀 /api/infra）：
 * 本文件聚合三个子域——服务商（provider）/ 桶（bucket）/ 文件（file）：
 * - 服务商：type 服务商类型（LOCAL / MIN_IO / ALI_OSS）、config 凭证（按 type 决定结构）、
 *   priority 优先级、status 启用状态、features 特性位（DEFAULT 默认服务商）
 * - 桶：挂在某个服务商下（providerId），alias 桶别名、name 实际桶名、allowSuffix/forbiddenSuffix
 *   后缀限制、limitFileSize 大小上限、alcType 访问权限（PUBLIC/PRIVATE）、features（DEFAULT 默认桶）
 * - 文件：由 /oss/file/upload 上传创建，fileType 分类、providerId/bucketId 归属、
 *   bizType/bizNo 业务标识；下载经 /oss/get-urls 换取可访问地址
 * - 桶配置与服务商分开维护，桶走独立的 /oss/provider/bucket/** 接口
 * - 同类型（type）服务商只维护一份配置；新增/编辑不传审计字段，操作人由后端从登录上下文注入
 */

/* ============================ OSS 服务商（oss/provider） ============================ */

/**
 * OSS 供应商（对象存储服务商）模块接口
 * @description 对接 infra-server /oss/provider/**（基础设施域，代理前缀 /api/infra）：
 * - 查询/保存接口以 POST + JSON body 提交；更新走 updateById（null 忽略、空串/空数组会写入）
 * - 桶配置与服务商分开维护，桶走独立的 /oss/provider/bucket/** 接口（见 oss 桶子域）
 * - 同一类型（type）的服务商只维护一份配置：新增 type 必填，编辑时 type 锁定不可变更
 * - 凭证等差异化参数收敛到 config（Map<String, Object>），结构由 type 决定：
 *   MIN_IO / ALI_OSS 为 OssConfig（accessKey / accessSecret / region），LOCAL 为 LocalConfig（rootPath）
 * - config.accessSecret 为敏感字段：新增必填，编辑留空/缺省表示不修改
 * - 新增/编辑不传审计字段，操作人由后端从登录上下文注入（与 iam 域约定一致）
 */

/** web-options 缓存路径 */
const OSS_PROVIDER_OPTIONS_PATH = '/infra/oss/provider/web-options';

/** 服务商类型（对应后端 OssProvider.Type） */
export type OssProviderType = 'ALI_OSS' | 'LOCAL' | 'MIN_IO';

/** 服务商特性位（对应后端 OssProvider.Feature） */
export type OssProviderFeature = 'DEFAULT';

/**
 * 服务商配置 - 本地文件存储（LocalConfig）
 * @description 对应后端 OssProvider.LocalConfig，用于 LOCAL（本地文件）；仅含根路径 rootPath
 */
export interface OssProviderLocalConfig {
  /** 本地文件存储根路径 */
  rootPath?: string;
}

/**
 * 服务商配置（OssConfig）
 * @description 对应后端 OssProvider.OssConfig，用于 MIN_IO / ALI_OSS；
 * LOCAL（本地文件）使用 LocalConfig，不使用 OssConfig
 */
export interface OssProviderOssConfig {
  /** AccessKey */
  accessKey?: string;
  /** AccessSecret（敏感字段：编辑时留空/缺省表示不修改） */
  accessSecret?: string;
  /** 区域（region） */
  region?: string;
}

/**
 * 判断服务商类型是否使用 OssConfig（对象存储配置）
 * @description 与后端 Type.configClazz 对齐：LOCAL → LocalConfig；MIN_IO / ALI_OSS → OssConfig
 */
export function isOssConfigType(type?: OssProviderType) {
  return type === 'ALI_OSS' || type === 'MIN_IO';
}

/**
 * 判断服务商类型是否使用 LocalConfig（本地文件配置）
 * @description 与后端 Type.configClazz 对齐：LOCAL → LocalConfig
 */
export function isLocalConfigType(type?: OssProviderType) {
  return type === 'LOCAL';
}

/** OSS 供应商实体/DTO */
export interface OssProviderDTO extends BaseDTO {
  /** 服务商类型（FILE 本地文件 / MIN_IO / ALI_OSS） */
  type?: OssProviderType;
  /** 访问端点（endpoint） */
  endpoint?: string;
  /**
   * 服务商配置
   * @description 结构由 type 决定（Map<String, Object>）：
   * MIN_IO / ALI_OSS → OssConfig { accessKey, accessSecret, region }；LOCAL → LocalConfig { rootPath }
   */
  config?: Record<string, unknown>;
  /** 优先级（数值越小优先级越高，多服务商时按此排序使用） */
  priority?: number;
  /** 启用状态（EnableEnum） */
  status?: EnableStatus;
  /** 特性位（DEFAULT 表示默认服务商：调用方未指定类型时选择它） */
  features?: OssProviderFeature[];
}

/** 供应商查询条件（PageReq 继承 ListReq） */
export interface OssProviderPageQuery extends PageParams {
  /** 服务商类型（精确匹配） */
  type?: OssProviderType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 供应商列表查询条件（不分页，默认 limit 200） */
export interface OssProviderListQuery {
  /** 服务商类型（精确匹配） */
  type?: OssProviderType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 返回条数上限（非数据库字段，缺省 200） */
  limitSize?: number;
}

/**
 * 供应商新增/修改参数
 * @description 仅业务字段 + 可选 id + 特性位改动；审计字段一律不传（由后端注入）
 */
export interface OssProviderUpsertParams extends BaseUpsertParams {
  /** 服务商类型（新增必填；同类型仅一份配置，编辑不可变更） */
  type: OssProviderType;
  /** 访问端点（endpoint） */
  endpoint?: string;
  /**
   * 服务商配置（结构由 type 决定）
   * @description MIN_IO / ALI_OSS 传 OssConfig（accessSecret 编辑留空表示不修改）；
   * LOCAL 传 LocalConfig { rootPath }
   */
  config?: Record<string, unknown>;
  /** 优先级（数值越小优先级越高） */
  priority?: number;
  /** 启用状态（EnableEnum） */
  status: EnableStatus;
  /** 启用的特性位（如设为默认服务商传 ['DEFAULT']） */
  enabledFeatures?: OssProviderFeature[];
  /** 停用的特性位（与 enabledFeatures 互斥，二选一传值） */
  disabledFeatures?: OssProviderFeature[];
}

/** 内置服务商类型字典（web-options 不可用时的兜底） */
const PROVIDER_TYPE_OPTIONS: WebOption[] = [
  { code: 'LOCAL', name: '本地文件' },
  { code: 'MIN_IO', name: 'MIN_IO 存储' },
  { code: 'ALI_OSS', name: '阿里 OSS' },
];

/** 内置服务商特性字典（web-options 不可用时的兜底） */
const PROVIDER_FEATURE_OPTIONS: WebOption[] = [
  { code: 'DEFAULT', name: '默认服务商' },
];

/**
 * 服务商字典（web-options）
 * @description POST /oss/provider/web-options，返回 { status: [...], types: [...], features: [...] }
 */
async function ossProviderWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OSS_PROVIDER_OPTIONS_PATH);
}

/**
 * 服务商分页查询
 * @description POST /oss/provider/page；空字段一律不传，sort 缺省时后端按 id__DESC
 */
export async function getOssProviderPageApi(params: OssProviderPageQuery) {
  return requestClient.post<PageResult<OssProviderDTO>>(
    '/infra/oss/provider/page',
    params,
  );
}

/**
 * 服务商列表（不分页）
 * @description POST /oss/provider/list；用于桶页面选择所属服务商等下拉场景
 */
export async function getOssProviderListApi(params?: OssProviderListQuery) {
  return requestClient.post<OssProviderDTO[]>(
    '/infra/oss/provider/list',
    params ?? {},
  );
}

/** 服务商详情（POST /oss/provider/detail） */
export async function getOssProviderDetailApi(id: number) {
  return requestClient.post<OssProviderDTO>('/infra/oss/provider/detail', {
    id,
  });
}

/**
 * 新增/修改服务商（幂等 upsert）
 * @description POST /oss/provider/upsert：带 id 更新、不带 id 新增；
 * 特性位通过 enabledFeatures/disabledFeatures 叠加，审计字段由后端注入
 */
export async function upsertOssProviderApi(params: OssProviderUpsertParams) {
  return requestClient.post<{ provider: OssProviderDTO }>(
    '/infra/oss/provider/upsert',
    params,
  );
}

/**
 * 服务商状态下拉选项
 * @description 优先取 web-options status 组（已缓存）；不可用时用 EnableEnum 内置字典兜底
 */
export function getOssProviderStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OSS_PROVIDER_OPTIONS_PATH, ossProviderWebOptionsApi)
    .then((groups) =>
      groups.status?.length ? groups.status : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/**
 * 服务商类型下拉选项
 * @description 优先取 web-options types 组（已缓存）；不可用时用内置字典兜底
 */
export function getOssProviderTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OSS_PROVIDER_OPTIONS_PATH, ossProviderWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : PROVIDER_TYPE_OPTIONS,
    )
    .catch(() => PROVIDER_TYPE_OPTIONS);
}

/**
 * 服务商特性下拉选项
 * @description 优先取 web-options features 组（已缓存）；不可用时用内置字典兜底
 */
export function getOssProviderFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OSS_PROVIDER_OPTIONS_PATH, ossProviderWebOptionsApi)
    .then((groups) =>
      groups.features?.length ? groups.features : PROVIDER_FEATURE_OPTIONS,
    )
    .catch(() => PROVIDER_FEATURE_OPTIONS);
}

/* ============================ OSS 桶配置（oss/provider/bucket） ============================ */

/**
 * OSS 桶配置模块接口
 * @description 对接 infra-server /oss/provider/bucket/**（基础设施域，代理前缀 /api/infra）：
 * 桶与服务商分开维护，各自提交保存（前端按服务商维度独立管理桶列表）
 * - 查询/保存接口以 POST + JSON body 提交；更新走 updateById（null 忽略、空串/空数组会写入）
 * - 新增桶：providerId/alias/name 必填，同服务商下 alias 唯一
 * - 修改桶：所属服务商不可变更（后端校验），alias 变更需同服务商下唯一
 * - 优先级 priority：数值越小优先级越高，多服务商时按此排序使用
 * - 默认桶通过特性位 Feature.DEFAULT 表达（enabledFeatures/disabledFeatures）
 * - 新增/编辑不传审计字段，操作人由后端从登录上下文注入（与 iam 域约定一致）
 */

/** web-options 缓存路径 */
const OSS_BUCKET_OPTIONS_PATH = '/infra/oss/provider/bucket/web-options';

/** 桶访问权限（对应后端 OssProviderBucket.AlcType） */
export type AlcType = 'PRIVATE' | 'PUBLIC';

/** 桶特性位（对应后端 OssProviderBucket.Feature） */
export type OssBucketFeature = 'DEFAULT';

/** 桶配置 DTO */
export interface OssProviderBucketDTO {
  /** 桶 ID（新增桶为空；更新时回传已存在桶的 ID） */
  id?: number;
  /** 所属服务商 ID（oss_provider.id） */
  providerId?: number;
  /** 桶名称（云厂商实际 bucket 名） */
  name?: string;
  /** 桶别名（业务侧标识，如 avatar / receipt；上传时按 alias 选桶） */
  alias?: string;
  /** 允许的文件后缀（小写，不含点；空表示不限制），如 ["jpg", "png"] */
  allowSuffix?: string[];
  /** 禁止的文件后缀（小写，不含点；优先于 allowSuffix 判断） */
  forbiddenSuffix?: string[];
  /** 单文件大小上限（字节），0 或不传表示不限制 */
  limitFileSize?: number;
  /** 访问权限（AlcType：PUBLIC 公共 / PRIVATE 私有） */
  alcType?: AlcType;
  /** 优先级（数值越小优先级越高，多服务商时按此排序使用） */
  priority?: number;
  /** 启用状态（EnableEnum） */
  status?: EnableStatus;
  /** 特性位（DEFAULT 表示默认桶：调用方未指定别名时选择它） */
  features?: OssBucketFeature[];
  /** 创建人（仅展示） */
  creator?: null | string;
  /** 创建人 ID（仅展示） */
  creatorId?: null | number;
  /** 创建时间（仅展示） */
  createTime?: string;
  /** 修改人（仅展示） */
  modifier?: null | string;
  /** 修改人 ID（仅展示） */
  modifierId?: null | number;
  /** 修改时间（仅展示） */
  modifyTime?: string;
}

/** 桶分页查询参数 */
export interface OssBucketPageQuery extends PageParams {
  /** 所属服务商 ID（精确匹配；不传表示不限服务商） */
  providerId?: number;
  /** 桶别名（精确匹配） */
  alias?: string;
  /** 访问权限 */
  alcType?: AlcType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/**
 * 桶新增/修改参数
 * @description 仅业务字段 + 可选 id + 特性位改动；审计字段一律不传（由后端注入）
 */
export interface OssBucketUpsertParams extends BaseUpsertParams {
  /** 所属服务商 ID（新增必填；已存在桶不可变更） */
  providerId: number;
  /** 桶名称（云厂商实际 bucket 名） */
  name: string;
  /** 桶别名（同服务商下唯一） */
  alias: string;
  /** 允许的文件后缀（空数组表示不限制，显式传值以清空） */
  allowSuffix?: string[];
  /** 禁止的文件后缀（空数组表示无，显式传值以清空） */
  forbiddenSuffix?: string[];
  /** 单文件大小上限（字节），0 表示不限制 */
  limitFileSize?: number;
  /** 访问权限（AlcType） */
  alcType: AlcType;
  /** 优先级（数值越小优先级越高，不传时后端不更新） */
  priority?: number;
  /** 启用状态（EnableEnum） */
  status: EnableStatus;
  /** 启用的特性位（如设为默认桶传 ['DEFAULT']） */
  enabledFeatures?: OssBucketFeature[];
  /** 停用的特性位（与 enabledFeatures 互斥，二选一传值） */
  disabledFeatures?: OssBucketFeature[];
}

/** 内置桶访问权限字典（web-options 不可用时的兜底） */
const ALC_TYPE_OPTIONS: WebOption[] = [
  { code: 'PUBLIC', name: '公共' },
  { code: 'PRIVATE', name: '私有' },
];

/** 内置桶特性字典（web-options 不可用时的兜底） */
const BUCKET_FEATURE_OPTIONS: WebOption[] = [
  { code: 'DEFAULT', name: '默认桶' },
];

/**
 * 桶字典（web-options）
 * @description POST /oss/provider/bucket/web-options，
 * 返回 { status: [...], alcTypes: [...], features: [...] }
 */
async function ossBucketWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OSS_BUCKET_OPTIONS_PATH);
}

/**
 * 桶分页查询
 * @description POST /oss/provider/bucket/page；空字段一律不传，sort 缺省时后端按 id__DESC
 */
export async function getOssBucketPageApi(params: OssBucketPageQuery) {
  return requestClient.post<PageResult<OssProviderBucketDTO>>(
    '/infra/oss/provider/bucket/page',
    params,
  );
}

/** 桶详情（POST /oss/provider/bucket/detail） */
export async function getOssBucketDetailApi(id: number) {
  return requestClient.post<OssProviderBucketDTO>(
    '/infra/oss/provider/bucket/detail',
    { id },
  );
}

/**
 * 新增/修改桶（幂等 upsert）
 * @description POST /oss/provider/bucket/upsert：带 id 更新、不带 id 新增；
 * 特性位通过 enabledFeatures/disabledFeatures 叠加，审计字段由后端注入
 */
export async function upsertOssBucketApi(params: OssBucketUpsertParams) {
  return requestClient.post<{ bucket: OssProviderBucketDTO }>(
    '/infra/oss/provider/bucket/upsert',
    params,
  );
}

/**
 * 桶状态下拉选项
 * @description 优先取 web-options status 组（已缓存）；不可用时用 EnableEnum 内置字典兜底
 */
export function getOssBucketStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OSS_BUCKET_OPTIONS_PATH, ossBucketWebOptionsApi)
    .then((groups) =>
      groups.status?.length ? groups.status : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/**
 * 桶访问权限下拉选项
 * @description 优先取 web-options alcTypes 组（已缓存）；不可用时用内置字典兜底
 */
export function getAlcTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OSS_BUCKET_OPTIONS_PATH, ossBucketWebOptionsApi)
    .then((groups) =>
      groups.alcTypes?.length ? groups.alcTypes : ALC_TYPE_OPTIONS,
    )
    .catch(() => ALC_TYPE_OPTIONS);
}

/**
 * 桶特性下拉选项
 * @description 优先取 web-options features 组（已缓存）；不可用时用内置字典兜底
 */
export function getOssBucketFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OSS_BUCKET_OPTIONS_PATH, ossBucketWebOptionsApi)
    .then((groups) =>
      groups.features?.length ? groups.features : BUCKET_FEATURE_OPTIONS,
    )
    .catch(() => BUCKET_FEATURE_OPTIONS);
}

/* ============================ OSS 文件（oss/file） ============================ */

/**
 * OSS 文件模块接口
 * @description 对接 infra-server /oss/file/**（基础设施域，代理前缀 /api/infra）：
 * - 文件记录由 /oss/file/upload（multipart）上传创建，本模块接口用于列表/详情与下载
 * - 查询/详情以 POST + JSON body 提交；下载先经 /oss/get-urls 换取可访问地址
 * - 上传目标以服务商类型（providerType）+ 桶别名（bucketAlias）定位，缺省时由后端取默认配置
 */

/** web-options 缓存路径 */
const OSS_FILE_OPTIONS_PATH = '/infra/oss/file/web-options';

/** 文件分类（对应后端 OssFile.FileType） */
export type OssFileType = 'AUDIO' | 'DOC' | 'IMG' | 'OTHER' | 'PDF' | 'VIDEO';

/** 文件记录 DTO */
export interface OssFileDTO extends BaseDTO {
  /** 对象唯一 key（object key，即 provider + bucket 下的存储路径） */
  fileKey?: string;
  /** 所属服务商 ID（oss_provider.id） */
  providerId?: number;
  /** 所属桶 ID（oss_provider_bucket.id） */
  bucketId?: number;
  /** 原始文件名 */
  name?: string;
  /** 文件后缀（小写，不含点） */
  suffix?: string;
  /** 文件分类 */
  fileType?: OssFileType;
  /** MIME 类型 */
  mime?: string;
  /** 文件大小（字节） */
  size?: number;
  /** 文件内容 MD5（32 位十六进制） */
  md5?: string;
  /** 访问 URL（完整可访问地址） */
  url?: string;
  /** 业务类型（如 avatar / receipt / chat） */
  bizType?: string;
  /** 业务单号（业务侧标识，便于追溯） */
  bizNo?: string;
  /** 上传完成时间 */
  uploadTime?: string;
}

/** 文件分页查询参数 */
export interface OssFilePageQuery extends PageParams {
  /** 对象唯一 key（精确匹配） */
  fileKey?: string;
  /** 所属服务商 ID */
  providerId?: number;
  /** 所属桶 ID */
  bucketId?: number;
  /** 原始文件名（模糊匹配） */
  nameLike?: string;
  /** 文件后缀（精确匹配，不含点） */
  suffix?: string;
  /** 文件分类 */
  fileType?: OssFileType;
  /** 业务类型 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 文件内容 MD5 */
  md5?: string;
}

/** 内置文件分类字典（web-options 不可用时的兜底） */
const FILE_TYPE_OPTIONS: WebOption[] = [
  { code: 'IMG', name: '图片' },
  { code: 'VIDEO', name: '视频' },
  { code: 'DOC', name: '文档' },
  { code: 'PDF', name: 'PDF' },
  { code: 'AUDIO', name: '音频' },
  { code: 'OTHER', name: '其他' },
];

/**
 * 文件分类字典（web-options）
 * @description POST /oss/file/web-options，返回 { fileTypes: [...] }
 */
async function ossFileWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OSS_FILE_OPTIONS_PATH);
}

/**
 * 文件分页查询
 * @description POST /oss/file/page；空字段一律不传，sort 缺省时后端按 id__DESC
 */
export async function getOssFilePageApi(params: OssFilePageQuery) {
  return requestClient.post<PageResult<OssFileDTO>>(
    '/infra/oss/file/page',
    params,
  );
}

/** 文件详情（POST /oss/file/detail） */
export async function getOssFileDetailApi(id: number) {
  return requestClient.post<OssFileDTO>('/infra/oss/file/detail', { id });
}

/**
 * 批量换取可访问 URL
 * @description POST /oss/get-urls：入参为记录的原始访问地址集合（url），
 * 返回 url → 可访问地址映射（PRIVATE 桶经服务商生成临时签名地址；
 * LOCAL 等本就可达的地址原样返回）
 */
export async function getOssUrlsApi(urls: string[]) {
  return requestClient.post<Record<string, string>>('/infra/oss/get-urls', {
    urls,
  });
}

/**
 * 文件上传请求参数
 * @description POST /oss/file/upload（multipart/form-data）：
 * 目标以桶别名（bucketAlias）+ 服务商类型（providerType）定位，
 * 两者均可缺省（后端按 alias 匹配桶，未指定时取默认桶/默认服务商）
 */
export interface OssUploadFileReq {
  /** 上传的文件（FormData 的 file 字段） */
  file: Blob | File;
  /** 桶别名（oss_provider_bucket.alias；不传时后端取默认桶） */
  bucketAlias?: string;
  /** 服务商类型（LOCAL / MIN_IO / ALI_OSS；不传时后端取默认服务商） */
  providerType?: OssProviderType;
  /** 是否需要预览 URL（PRIVATE 桶可通过预览地址查看） */
  needPreviewUrl?: boolean;
  /** 业务类型（如 avatar / receipt，便于后续按类型检索） */
  bizType?: string;
  /** 业务单号（业务侧标识） */
  bizNo?: string;
}

/** 文件上传响应（POST /oss/file/upload 返回体） */
export interface OssUploadResp {
  /** 实际写入的桶别名 */
  bucketAlias?: string;
  /** 对象唯一 key（provider + bucket 下的存储路径） */
  fileKey?: string;
  /** 访问 URL */
  url?: string;
  /** 预览 URL（needPreviewUrl=true 时返回） */
  previewUrl?: string;
  /** 文件内容 MD5（32 位十六进制） */
  md5?: string;
}

/**
 * 上传文件（multipart/form-data）
 * @description POST /oss/file/upload；成功后后端已落文件记录，可直接刷新列表
 */
export async function uploadOssFileApi(params: OssUploadFileReq) {
  return requestClient.upload<OssUploadResp>('/infra/oss/file/upload', {
    ...params,
  });
}

/**
 * 文件分类下拉选项
 * @description 优先取 web-options fileTypes 组（已缓存）；不可用时用内置字典兜底
 */
export function getOssFileTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OSS_FILE_OPTIONS_PATH, ossFileWebOptionsApi)
    .then((groups) =>
      groups.fileTypes?.length ? groups.fileTypes : FILE_TYPE_OPTIONS,
    )
    .catch(() => FILE_TYPE_OPTIONS);
}
