/**
 * 报表查看器的取数契约
 * @description 组件只依赖 ReportLoader，不假设鉴权方式：
 * - 站内嵌入用默认实现（登录态 requestClient，见 defaultReportLoader）；
 * - 后续免登录公开链接只需实现同一份接口（携带 share token 的请求实例），
 *   ReportViewer 的 props 与渲染逻辑无需改动。
 */
import type { ReportDatasetDTO, ReportDefDTO, ReportResult } from '#/api';

import {
  executeReportApi,
  executeReportDatasetApi,
  getReportDatasetListApi,
  getReportDefDetailApi,
  getReportDefListApi,
} from '#/api';

/** 报表来源标识：id / code 二选一，优先 id */
export interface ReportRef {
  id?: number;
  code?: string;
}

/** 报表查看器取数实现 */
export interface ReportLoader {
  /** 取报表定义（需含 viewConfig） */
  detail(ref: ReportRef): Promise<ReportDefDTO>;
  /** 执行报表主数据集（列表模式渲染表格） */
  executeReport(
    ref: ReportRef,
    params?: Record<string, unknown>,
    limitSize?: number,
  ): Promise<ReportResult>;
  /** 按数据集 ID 执行（大屏各组件取数） */
  executeDataset(datasetId: number, limitSize?: number): Promise<ReportResult>;
  /** 数据集元数据（仅用于字段显示名，缺省时表头直接用结果列名） */
  listDatasets?(): Promise<ReportDatasetDTO[]>;
}

/** 默认实现：站内登录态接口（/report/**，token 由 requestClient 注入） */
export const defaultReportLoader: ReportLoader = {
  async detail({ code, id }) {
    if (id) {
      return getReportDefDetailApi(id);
    }
    // 后端 /def/detail 只接受 id，按编码取定义走 list 的精确查询
    const list = await getReportDefListApi({ code });
    const hit = list.find((item) => item.id);
    if (!hit) {
      throw new Error(`报表不存在：${code ?? ''}`);
    }
    return hit;
  },
  executeDataset(datasetId, limitSize) {
    return executeReportDatasetApi({ id: datasetId, limitSize });
  },
  executeReport({ code, id }, params, limitSize) {
    return executeReportApi({ code, id, limitSize, params });
  },
  listDatasets() {
    return getReportDatasetListApi({ limitSize: 500 });
  },
};
