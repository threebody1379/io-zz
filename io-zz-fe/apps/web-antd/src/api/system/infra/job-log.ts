import type { BaseDTO, PageParams, PageResult, StatGroupField } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 任务运行日志（JobLog）模块接口
 * @description 对接 infra-server /job-log/**（基础设施域，代理前缀 /api/infra）：
 * - 任务（调度作业）每次运行产生的日志，管理端只读查看：
 *   POST /job-log/page 分页查询、POST /job-log/list 列表查询、POST /job-log/detail 详情
 *   （详情传 { id } 即可），无新增/修改入口（save-batch 由后端任务链路自动上报落库）
 * - 分页请求体为共享 PageReq，共有查询字段：nameLike（名称模糊）、status（任务执行状态）、
 *   limitSize 等；job-log 专属但 PageReq 未声明的字段会被后端忽略（不影响查询，仅筛选不生效）
 * - 排序缺省时后端按 id__DESC（自增写入顺序即任务运行时间倒序），无需显式传 sort
 * - 状态枚举：SUCCESS（成功）/ FAIL（失败）；不含重试/运行中等中间态
 * - 审计字段：job-log 仅记录创建人/创建时间（落库即运行上报时刻），无修改人/修改时间
 * - 任务量统计走 POST /job-log/stat：过滤字段与分页查询一致（nameLike/status）
 *   + stat 聚合配置，用法同 /oplog/stat
 */

/** 任务运行状态（枚举，大写业务码） */
export type JobRunStatus = 'SUCCESS' | 'FAIL';

/** 任务运行日志 DTO */
export interface JobLogDTO extends BaseDTO {
  /** 来源服务名 */
  serverName?: string;
  /** 链路 traceId */
  traceId?: string;
  /** 任务名称 */
  name?: string;
  /** 处理类/handler */
  handler?: string;
  /** 执行状态 */
  status?: JobRunStatus;
  /** 运行上下文（JSON 对象） */
  context?: Record<string, unknown>;
  /** 运行结果（JSON 对象） */
  result?: Record<string, unknown>;
  /** 任务开始运行时间 */
  startTime?: string;
  /** 任务结束运行时间 */
  endTime?: string;
  /** 失败/异常信息 */
  errorMsg?: string;
}

/** 任务日志分页查询条件（共享 PageReq + 由 DTO 字段推导的筛选） */
export interface JobLogPageQuery extends PageParams {
  /** 任务名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 执行状态（精确匹配） */
  status?: JobRunStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 分页查询任务运行日志 */
export async function getJobLogPageApi(params: JobLogPageQuery) {
  return requestClient.post<PageResult<JobLogDTO>>('/infra/job-log/page', params);
}

/** 查询任务运行日志详情 */
export async function getJobLogDetailApi(id: number) {
  return requestClient.post<JobLogDTO>('/infra/job-log/detail', { id });
}

/** 统计指标项（聚合方式 + 参与聚合的字段 + 结果别名） */
export interface JobLogStatItem {
  /** 结果字段别名（作为返回 JSON 的 key，建议显式指定便于前端取值） */
  alias?: string;
  /** 参与聚合的字段（如按日志主键计数传 'id'） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN，对应后端 StatType 枚举） */
  statType: string;
}

/** 单组统计配置（分组字段 + 指标集合） */
export interface JobLogStatGroup {
  /** 分组字段（GroupField 结构，如 { field: 'serverName' }） */
  groupByFields: StatGroupField[];
  /** 聚合指标列表 */
  items: JobLogStatItem[];
}

/**
 * 任务日志统计请求参数（POST /job-log/stat）
 * @description 对应后端 StatReq：过滤条件 + stat 聚合配置
 * - 过滤字段取值语义与 JobLogPageQuery 一致（nameLike LIKE / status EQ）
 * - stat 为分组聚合配置，与 /oplog/stat 用法一致
 */
export interface JobLogStatParams {
  /** 任务名称（模糊匹配） */
  nameLike?: string;
  /** 执行状态（精确匹配） */
  status?: JobRunStatus;
  /** 统计配置（分组字段 + 聚合指标） */
  stat: JobLogStatGroup;
}

/** 任务日志统计结果行：分组字段值 + 各聚合指标值（未指定 alias 时 key 由后端决定） */
export interface JobLogStatRow {
  [key: string]: unknown;
}

/**
 * 任务量统计（分组聚合计数）
 * @description POST /job-log/stat，返回按 groupByFields 分组、items 逐项聚合后的行数组；
 * 例如按来源服务统计任务量：stat.groupByFields=[{ field: 'serverName' }]、
 * items=[{ statType: 'COUNT', field: 'id', alias: 'jobLogCount' }]，
 * 返回形如 [{ serverName: 'gateway', jobLogCount: n }, { serverName: 'iam', jobLogCount: m }]
 */
export async function getJobLogStatApi(params: JobLogStatParams) {
  return requestClient.post<JobLogStatRow[]>('/infra/job-log/stat', params);
}
