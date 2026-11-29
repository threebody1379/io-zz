// SNS 分析快照（sns_external_analysis_snapshot）模块接口
// 对接 sns-server /analysis/**（网关前缀 /sns，本地代理 /api/sns → http://localhost:8101）
// 约定：POST + JSON body；快照 append-only，数据仅由平台同步产生，无手工 upsert。
//
// 关键契约：
// - 同一统计日可多次采集，通过 statDate + collectTime 追溯历史；
// - metrics 按 metricType 存放平台原始指标，键口径见 SNS_ANALYSIS_METRIC_KEY_LABELS；
// - /analysis/sync 单次最多同步 7 天，不传日期默认同步昨天（平台数据 T+1）。
import type { BaseDTO, PageParams, PageResult, WebOption } from '../common';

import { requestClient } from '#/api/request';

import { getSnsAccountPlatformOptions } from './account';

/** 平台大类（对应后端 Account.Platform） */
export type SnsAnalysisPlatform = 'WECHAT' | 'XIAOHONGSHU';

/** 指标类型（对应后端 AnalysisSnapshot.MetricType） */
export type SnsAnalysisMetricType = 'ACCOUNT_OVERVIEW' | 'FAN' | 'ARTICLE' | 'MESSAGE';

/** 指标类型字典（后端 /analysis/web-options 的 metricTypes 兜底） */
export const SNS_ANALYSIS_METRIC_TYPE_OPTIONS: WebOption[] = [
  { code: 'ACCOUNT_OVERVIEW', name: '账号概览' },
  { code: 'FAN', name: '粉丝分析' },
  { code: 'ARTICLE', name: '内容分析' },
  { code: 'MESSAGE', name: '消息分析' },
];

/** metrics JSON 的键 → 中文标签（对应后端 AnalysisSnapshot.MetricKey） */
export const SNS_ANALYSIS_METRIC_KEY_LABELS: Record<string, string> = {
  newUser: '新增用户',
  cancelUser: '取消关注',
  cumulateUser: '累计关注',
  articleReadUser: '图文阅读人数',
  articleReadCount: '图文阅读次数',
  articleShareUser: '图文分享人数',
  messageUser: '消息人数',
  messageCount: '消息条数',
};

/** SNS 分析快照实体 */
export interface SnsAnalysisSnapshotDTO extends BaseDTO {
  /** 平台大类 */
  platform?: SnsAnalysisPlatform;
  /** 所属账号 sns_external_account.id */
  accountId?: number;
  /** 指标类型 */
  metricType?: SnsAnalysisMetricType;
  /** 指标归属日期（YYYY-MM-DD） */
  statDate?: string;
  /** 实际采集时间 */
  collectTime?: string;
  /** 平台原始指标，按 metricType 取子集 */
  metrics?: null | Record<string, unknown>;
}

/** 分页查询参数 */
export interface SnsAnalysisPageQuery extends PageParams {
  id?: number;
  /** 所属账号（精确匹配） */
  accountId?: number;
  /** 平台（精确匹配） */
  platform?: SnsAnalysisPlatform;
  /** 指标类型（精确匹配） */
  metricType?: SnsAnalysisMetricType;
  /** 统计日期起（含） */
  statDateFrom?: string;
  /** 统计日期止（含） */
  statDateTo?: string;
  /** 采集时间起（含） */
  collectTimeFrom?: string;
  /** 采集时间止（不含） */
  collectTimeTo?: string;
  /** 排序，形如 statDate__DESC；缺省后端按 statDate / collectTime 倒序 */
  sort?: string[];
}

/** 列表查询参数（分页参数之外同 SnsAnalysisPageQuery） */
export interface SnsAnalysisListQuery
  extends Omit<SnsAnalysisPageQuery, 'page' | 'pageSize'> {
  /** 最大返回条数，缺省 200 */
  limitSize?: number;
}

/** 手动同步请求 */
export interface SnsAnalysisSyncParams {
  accountId: number;
  metricType: SnsAnalysisMetricType;
  /** 开始日期（含）；不传默认昨天 */
  statDate?: string;
  /** 结束日期（含）；不传与 statDate 相同 */
  endDate?: string;
}

/** 手动同步结果 */
export interface SnsAnalysisSyncResult {
  accountId?: number;
  platform?: SnsAnalysisPlatform;
  metricType?: SnsAnalysisMetricType;
  statDateFrom?: string;
  statDateTo?: string;
  /** 平台返回的数据点数 */
  collected?: number;
  /** 实际落库条数 */
  inserted?: number;
}

/** 分析字典响应 */
export interface SnsAnalysisWebOptions {
  platforms: WebOption[];
  metricTypes: WebOption[];
  metricKeys: WebOption[];
}

/** 平台下拉（复用账号域，避免两处枚举漂移） */
export function getSnsAnalysisPlatformOptions() {
  return getSnsAccountPlatformOptions();
}

/** 分析字典（指标类型 / 指标键 / 平台） */
export async function getSnsAnalysisWebOptionsApi() {
  return requestClient.post<SnsAnalysisWebOptions>('/sns/analysis/web-options', {});
}

/** 分页查询分析快照 */
export async function getSnsAnalysisPageApi(params: SnsAnalysisPageQuery) {
  return requestClient.post<PageResult<SnsAnalysisSnapshotDTO>>(
    '/sns/analysis/page',
    params,
  );
}

/** 查询分析快照列表（不分页） */
export async function getSnsAnalysisListApi(params: SnsAnalysisListQuery) {
  return requestClient.post<SnsAnalysisSnapshotDTO[]>('/sns/analysis/list', params);
}

/** 快照详情（按 id 取首条） */
export async function getSnsAnalysisDetailApi(id: number) {
  return requestClient.post<SnsAnalysisSnapshotDTO>('/sns/analysis/detail', { id });
}

/** 每种指标类型的最新快照 */
export async function getSnsAnalysisLatestApi(params: SnsAnalysisListQuery) {
  return requestClient.post<SnsAnalysisSnapshotDTO[]>('/sns/analysis/latest', params);
}

/** 从平台手动同步分析数据 */
export async function syncSnsAnalysisApi(params: SnsAnalysisSyncParams) {
  return requestClient.post<SnsAnalysisSyncResult>('/sns/analysis/sync', params);
}

/** 指标展示项（按已知键顺序输出，未知键追加在末尾） */
export interface SnsAnalysisMetricItem {
  label: string;
  value: string;
}

/** metrics 转成可展示的「标签 + 值」列表 */
export function formatSnsAnalysisMetrics(
  metrics?: null | Record<string, unknown>,
): SnsAnalysisMetricItem[] {
  if (!metrics) return [];
  const result: SnsAnalysisMetricItem[] = [];
  for (const [key, label] of Object.entries(SNS_ANALYSIS_METRIC_KEY_LABELS)) {
    const value = metrics[key];
    if (value !== undefined && value !== null && value !== '') {
      result.push({ label, value: String(value) });
    }
  }
  for (const [key, value] of Object.entries(metrics)) {
    if (key in SNS_ANALYSIS_METRIC_KEY_LABELS) continue;
    if (value !== undefined && value !== null && value !== '') {
      result.push({ label: key, value: String(value) });
    }
  }
  return result;
}

/** 取单个指标键的数值，非法值按 0 处理 */
export function pickSnsAnalysisMetric(
  metrics: null | Record<string, unknown> | undefined,
  key: string,
): number {
  const value = Number(metrics?.[key]);
  return Number.isFinite(value) ? value : 0;
}
