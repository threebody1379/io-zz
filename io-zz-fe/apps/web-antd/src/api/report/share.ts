// 报表对外分享（无表方案）：分享参数编码进 code，preview 时解码。对接 report-server /share/**
// 网关 /report/** 剥掉前缀后落到服务内路径：/share/**；免登录公开端点为 /share/public/**

import type {
  ReportDatasetDTO,
  ReportDefDTO,
  ReportMode,
  ReportResult,
} from '#/api';

import { requestClient } from '#/api/request';

/* ============================ 分享链接生成（auth） ============================ */

/** 分享配置字典（仅刷新频率下限等前端用到的常量） */
export interface ReportShareWebOptions {
  refreshMin: number;
}

/** 生成分享链接参数：分享参数会编码进 code，无需落库 */
export interface ReportShareGenerateParams {
  /** 被分享的报表ID（report_def.id） */
  reportId: number;
  /** 刷新频率（秒），最低 30，缺省 30 */
  refreshInterval?: number;
  /** 有效期至（null/undefined 长期有效），ISO 字符串 */
  expireAt?: string;
}

/** 生成的分享链接结果 */
export interface ReportShareShortLink {
  /** 分享令牌（长链参数 = /share/report/{code}） */
  code: string;
  /** 短链完整 URL */
  shortUrl: string;
  /** 有效期至（透传，便于前端展示） */
  expireAt?: string;
}

export async function getReportShareWebOptionsApi() {
  return requestClient.post<ReportShareWebOptions>('/report/share/web-options', {});
}

/** 生成分享链接：编码参数得到 code，并借基础服务短链接口得到短链 */
export async function generateReportShareLinkApi(
  params: ReportShareGenerateParams,
) {
  return requestClient.post<ReportShareShortLink>(
    '/report/share/short-link',
    params,
  );
}

/* ============================ 免登录公开访问（anonymous） ============================ */

/** 分享页初始化返回：报表定义 + 引用数据集 + 刷新/有效期配置 */
export interface ReportSharePublicView {
  def: ReportDefDTO;
  datasets: ReportDatasetDTO[];
  refreshInterval: number;
  expireAt?: string;
  mode: ReportMode;
}

/** 免登录执行参数 */
export interface ReportSharePublicExecuteParams {
  /** 分享令牌（即长链路径参数） */
  code: string;
  /** 数据集ID：大屏组件按自身引用的数据集取数时传；不传用报表主数据集 */
  datasetId?: number;
  /** DSL 命名参数 */
  params?: Record<string, unknown>;
  /** 手写 SPL 位置参数 */
  args?: unknown[];
  /** 最大返回行数 */
  limitSize?: number;
}

/** 分享页初始化：解码 code 取报表定义 + 数据集 + 刷新/有效期配置 */
export async function getReportSharePublicViewApi(code: string) {
  return requestClient.post<ReportSharePublicView>('/report/share/public/view', {
    code,
  });
}

/** 免登录执行报表（主数据集或指定组件数据集） */
export async function executeReportShareApi(
  params: ReportSharePublicExecuteParams,
) {
  return requestClient.post<ReportResult>(
    '/report/share/public/execute',
    params,
  );
}
