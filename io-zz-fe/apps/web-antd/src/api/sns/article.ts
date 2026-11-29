// SNS 文章（sns_external_article）模块接口
// 对接 sns-server /article/**（网关前缀 /sns，本地代理 /api/sns → http://localhost:8101）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入。
//
// 关键契约：
// - platform 由所属账号推导，身份字段（accountId / platform）创建后不可修改；
// - platformArticleId / status / publishTime / publishError 由发布流程维护，upsert 不接受；
// - 仅 DRAFT / PUBLISH_FAILED 可编辑与发布；发布失败不抛异常，返回的 DTO 带 PUBLISH_FAILED 与 publishError；
// - ext 放平台差异字段：微信 thumb_media_id（永久封面素材）/ digest，小程序不支持图文发布。
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/sns/article/web-options';

/** 平台大类（对应后端 Account.Platform） */
export type SnsArticlePlatform = 'WECHAT' | 'XIAOHONGSHU';

/** 正文格式（对应后端 Article.ContentType） */
export type SnsArticleContentType =
  | 'HTML'
  | 'MARKDOWN'
  | 'TEXT'
  | 'XHS_STRUCTURED';

/** 文章状态（对应后端 Article.ArticleStatus） */
export type SnsArticleStatus =
  | 'DRAFT'
  | 'PUBLISHING'
  | 'PUBLISHED'
  | 'PUBLISH_FAILED';

/** 正文格式兜底字典 */
export const SNS_ARTICLE_CONTENT_TYPE_OPTIONS: WebOption[] = [
  { code: 'HTML', name: 'HTML 富文本' },
  { code: 'MARKDOWN', name: 'Markdown' },
  { code: 'TEXT', name: '纯文本' },
  { code: 'XHS_STRUCTURED', name: '小红书结构化笔记' },
];

/** 文章状态兜底字典 */
export const SNS_ARTICLE_STATUS_OPTIONS: WebOption[] = [
  { code: 'DRAFT', name: '草稿' },
  { code: 'PUBLISHING', name: '发布中' },
  { code: 'PUBLISHED', name: '已发布' },
  { code: 'PUBLISH_FAILED', name: '发布失败' },
];

/** SNS 文章实体 */
export interface SnsArticleDTO extends BaseDTO {
  /** 平台大类（由所属账号推导） */
  platform?: SnsArticlePlatform;
  /** 所属账号 sns_external_account.id */
  accountId?: number;
  /** 所属账号展示名（后端批量装配） */
  accountName?: string;
  /** 平台文章 / 发布任务 ID，草稿期为空 */
  platformArticleId?: string;
  /** 正文格式 */
  contentType?: SnsArticleContentType;
  /** 标题 */
  title?: string;
  /** 正文（格式见 contentType） */
  content?: string;
  /** 封面地址 */
  coverUrl?: string;
  /** 状态 */
  status?: SnsArticleStatus;
  /** 平台发布时间 */
  publishTime?: string;
  /** 发布失败原因（脱敏） */
  publishError?: string;
  /** 平台差异扩展字段 */
  ext?: Record<string, unknown>;
}

/** 分页查询参数 */
export interface SnsArticlePageQuery extends PageParams {
  id?: number;
  /** 所属账号（精确匹配） */
  accountId?: number;
  /** 平台（精确匹配） */
  platform?: SnsArticlePlatform;
  /** 正文格式（精确匹配） */
  contentType?: SnsArticleContentType;
  /** 状态（精确匹配） */
  status?: SnsArticleStatus;
  /** 平台文章 ID（精确匹配） */
  platformArticleId?: string;
  /** 标题（模糊匹配） */
  titleLike?: string;
  /** 排序，形如 id__DESC；缺省后端按 id DESC */
  sort?: string[];
}

/** 新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface SnsArticleUpsertParams extends BaseUpsertParams {
  /** 新增必填，创建后不可修改 */
  accountId: number;
  /** 平台，由账号推导；传错与账号不一致会报错 */
  platform?: SnsArticlePlatform;
  contentType?: SnsArticleContentType;
  title: string;
  content?: string;
  /** 非空字符串，清空传空串 */
  coverUrl?: string;
  /** 平台差异字段（微信 digest / thumb_media_id） */
  ext?: Record<string, unknown>;
  /** 需要显式置空的实体属性名（仅 content / ext） */
  updateNullFields?: string[];
}

/** web-options 原始结构 */
async function snsArticleWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 文章 web-options（含内置兜底） */
export function getSnsArticleWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, snsArticleWebOptionsApi).catch(() => ({
    contentTypes: SNS_ARTICLE_CONTENT_TYPE_OPTIONS,
    statuses: SNS_ARTICLE_STATUS_OPTIONS,
  }));
}

/** 正文格式下拉选项 */
export function getSnsArticleContentTypeOptions(): Promise<WebOption[]> {
  return getSnsArticleWebOptions().then((groups) =>
    groups.contentTypes?.length
      ? groups.contentTypes
      : SNS_ARTICLE_CONTENT_TYPE_OPTIONS,
  );
}

/** 文章状态下拉选项 */
export function getSnsArticleStatusOptions(): Promise<WebOption[]> {
  return getSnsArticleWebOptions().then((groups) =>
    groups.statuses?.length ? groups.statuses : SNS_ARTICLE_STATUS_OPTIONS,
  );
}

/** 分页查询文章 */
export async function getSnsArticlePageApi(params: SnsArticlePageQuery) {
  return requestClient.post<PageResult<SnsArticleDTO>>(
    '/sns/article/page',
    params,
  );
}

/** 文章详情（后端 detail 复用 list 的过滤条件，按 id 取首条） */
export async function getSnsArticleDetailApi(id: number) {
  return requestClient.post<SnsArticleDTO>('/sns/article/detail', { id });
}

/** 新增/修改文章（幂等 upsert） */
export async function upsertSnsArticleApi(params: SnsArticleUpsertParams) {
  return requestClient.post<{ article: SnsArticleDTO }>(
    '/sns/article/upsert',
    params,
  );
}

/** 发布文章：失败时返回带 PUBLISH_FAILED / publishError 的文章，不抛异常 */
export async function publishSnsArticleApi(id: number) {
  return requestClient.post<SnsArticleDTO>('/sns/article/publish', { id });
}
