import type { BaseDTO, PageParams, PageResult } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 下载中心（DtsTask）模块接口
 * @description 对接 infra-server /dts-task/**（基础设施域，代理前缀 /api/infra）：
 * 本模块为「下载中心」提供导入/导出异步任务的查询与下载能力，无新增/修改入口：
 * - 异步导出（如用户列表导出）提交后由后端写入一条 DtsTask（type=EXPORT，status 经历
 *   PENDING → PROCESSING → SUCCESS/FAIL），生成文件后 url 透出可下载地址
 * - 查询/详情接口以 POST + JSON body 提交，分页走共享 PageReq：
 *   过滤字段 nameLike（文件名模糊）、code（业务码）、status（任务状态）、type（IMPORT/EXPORT）
 * - sort 缺省时后端按 id__DESC（自增写入顺序即任务创建时间倒序），无需显式传 sort
 * - 状态枚举：PENDING（待处理）/ PROCESSING（处理中）/ SUCCESS（成功）/ FAIL（失败）
 * - 类型枚举：IMPORT（导入）/ EXPORT（导出）
 * - 下载：取 DtsTaskDTO.url（生成的文件访问地址），经 /oss/get-urls 换取可访问地址后触发下载
 */

/** 任务类型（IMPORT 导入 / EXPORT 导出） */
export type DtsTaskType = 'IMPORT' | 'EXPORT';

/** 任务状态（PENDING 待处理 / PROCESSING 处理中 / SUCCESS 成功 / FAIL 失败） */
export type DtsTaskStatus = 'FAIL' | 'PENDING' | 'PROCESSING' | 'SUCCESS';

/** 下载中心任务 DTO */
export interface DtsTaskDTO extends BaseDTO {
  /** 来源服务名（如 iam-server 触发的导出归属服务） */
  servername?: string;
  /** 业务场景标识（如 user-export，便于按场景归类） */
  scene?: string;
  /** 任务类型 */
  type?: DtsTaskType;
  /** 任务状态 */
  status?: DtsTaskStatus;
  /** 文件名（生成后的导出文件名称） */
  filename?: string;
  /** 文件访问地址（SUCCESS 后可用，经 /oss/get-urls 换取可访问地址后下载） */
  url?: string;
  /** 失败原因（status=FAIL 时由后端填充） */
  failMsg?: string;
  /** 处理数据行数（SUCCESS 后由后端回填） */
  rowCount?: number;
  /** 任务结束时间 */
  endTime?: string;
}

/** 下载中心任务分页查询条件（共享 PageReq） */
export interface DtsTaskPageQuery extends PageParams {
  /** 文件名（模糊匹配，nameLike） */
  nameLike?: string;
  /** 业务码（精确匹配） */
  code?: string;
  /** 任务类型（精确匹配） */
  type?: DtsTaskType;
  /** 任务状态（精确匹配） */
  status?: DtsTaskStatus;
}

/** 任务类型下拉选项（内置兜底，与后端枚举 desc 对齐） */
export const DTS_TASK_TYPE_OPTIONS: { label: string; value: DtsTaskType }[] = [
  { label: '导入', value: 'IMPORT' },
  { label: '导出', value: 'EXPORT' },
];

/** 任务状态下拉选项（内置兜底，与后端枚举 desc 对齐） */
export const DTS_TASK_STATUS_OPTIONS: { label: string; value: DtsTaskStatus }[] = [
  { label: '待处理', value: 'PENDING' },
  { label: '处理中', value: 'PROCESSING' },
  { label: '成功', value: 'SUCCESS' },
  { label: '失败', value: 'FAIL' },
];

/** 任务类型 → 中文文案 */
export function dtsTaskTypeText(type?: DtsTaskType) {
  return DTS_TASK_TYPE_OPTIONS.find((o) => o.value === type)?.label ?? type ?? '-';
}

/** 任务状态 → 中文文案 */
export function dtsTaskStatusText(status?: DtsTaskStatus) {
  return DTS_TASK_STATUS_OPTIONS.find((o) => o.value === status)?.label ?? status ?? '-';
}

/** 任务状态 → Tag 颜色 */
export function dtsTaskStatusColor(status?: DtsTaskStatus) {
  switch (status) {
    case 'PENDING': {
      return 'default';
    }
    case 'PROCESSING': {
      return 'processing';
    }
    case 'SUCCESS': {
      return 'success';
    }
    case 'FAIL': {
      return 'error';
    }
    default: {
      return 'default';
    }
  }
}

/**
 * 下载中心任务分页查询
 * @description POST /dts-task/page；空字段一律不传，sort 缺省时后端按 id__DESC
 */
export async function getDtsTaskPageApi(params: DtsTaskPageQuery) {
  return requestClient.post<PageResult<DtsTaskDTO>>('/infra/dts-task/page', params);
}

/** 下载中心任务详情（POST /dts-task/detail，传 { id }） */
export async function getDtsTaskDetailApi(id: number) {
  return requestClient.post<DtsTaskDTO>('/infra/dts-task/detail', { id });
}
