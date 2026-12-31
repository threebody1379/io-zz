import type { BaseDTO, PageParams, PageResult, StatGroupField } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 操作日志（Oplog）模块接口
 * @description 对接 infra-server /oplog/**（基础设施域，代理前缀 /api/infra）：
 * - 操作日志由各服务上报链路（/oplog/save-batch）自动落库，管理端只读查看：
 *   POST /oplog/page 分页查询、POST /oplog/detail 详情（传 { id }），无新增/修改入口
 * - 分页请求体为共享 PageReq：oplog 专属查询字段（serverName/traceId/nameLike）
 *   依据 OplogDTO 字段与通用查询命名约定推导；若后端 OplogPageReq 实现不一致，
 *   多余字段会被忽略（不影响查询，仅相应筛选不生效），需与后端对齐后修正
 * - 排序缺省时后端按 id__DESC（自增写入顺序即操作时间倒序），无需显式传 sort
 * - 审计字段：oplog 仅记录创建人/创建时间（落库即操作上报时刻），无修改人/修改时间
 * - 操作量统计走 POST /oplog/stat：过滤字段与分页查询一致（serverName/traceId/nameLike）
 *   + stat 聚合配置，用法同 /account-session/stat
 */

/** 操作日志 DTO */
export interface OplogDTO extends BaseDTO {
  /** 来源服务名 */
  serverName?: string;
  /** 链路 traceId */
  traceId?: string;
  /** 操作名称 */
  name?: string;
  /** 处理类/handler */
  handler?: string;
  /** 请求路径 */
  url?: string;
  /** 客户端 IP */
  ip?: string;
  /** 请求内容（JSON 字符串） */
  req?: string;
  /** 响应内容（JSON 字符串） */
  resp?: string;
  /** 操作发生时间 */
  opTime?: string;
  /** 耗时（毫秒） */
  timeCost?: number;
}

/** 日志分页查询条件 */
export interface OplogPageQuery extends PageParams {
  /** 操作名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 来源服务（精确匹配） */
  serverName?: string;
  /** 链路 traceId（精确匹配） */
  traceId?: string;
}

/** 分页查询操作日志 */
export async function getOplogPageApi(params: OplogPageQuery) {
  return requestClient.post<PageResult<OplogDTO>>('/infra/oplog/page', params);
}

/** 查询操作日志详情 */
export async function getOplogDetailApi(id: number) {
  return requestClient.post<OplogDTO>('/infra/oplog/detail', { id });
}

/** 统计指标项（聚合方式 + 参与聚合的字段 + 结果别名） */
export interface OplogStatItem {
  /** 结果字段别名（作为返回 JSON 的 key，建议显式指定便于前端取值） */
  alias?: string;
  /** 参与聚合的字段（如按日志主键计数传 'id'） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN，对应后端 StatType 枚举） */
  statType: string;
}

/** 单组统计配置（分组字段 + 指标集合） */
export interface OplogStatGroup {
  /** 分组字段（GroupField 结构，如 { field: 'serverName' }） */
  groupByFields: StatGroupField[];
  /** 聚合指标列表 */
  items: OplogStatItem[];
}

/**
 * 操作日志统计请求参数（POST /oplog/stat）
 * @description 对应后端 StatReq：过滤条件 + stat 聚合配置
 * - 过滤字段取值语义与 OplogPageQuery 一致（serverName EQ / traceId EQ / nameLike LIKE）
 * - stat 为分组聚合配置，与 /account-session/stat 用法一致
 */
export interface OplogStatParams {
  /** 操作名称（模糊匹配） */
  nameLike?: string;
  /** 来源服务（精确匹配） */
  serverName?: string;
  /** 链路 traceId（精确匹配） */
  traceId?: string;
  /** 统计配置（分组字段 + 聚合指标） */
  stat: OplogStatGroup;
}

/** 操作日志统计结果行：分组字段值 + 各聚合指标值（未指定 alias 时 key 由后端决定） */
export interface OplogStatRow {
  [key: string]: unknown;
}

/**
 * 操作量统计（分组聚合计数）
 * @description POST /oplog/stat，返回按 groupByFields 分组、items 逐项聚合后的行数组；
 * 例如按来源服务统计操作量：stat.groupByFields=[{ field: 'serverName' }]、
 * items=[{ statType: 'COUNT', field: 'id', alias: 'oplogCount' }]，
 * 返回形如 [{ serverName: 'gateway', oplogCount: n }, { serverName: 'iam', oplogCount: m }]
 */
export async function getOplogStatApi(params: OplogStatParams) {
  return requestClient.post<OplogStatRow[]>('/infra/oplog/stat', params);
}
