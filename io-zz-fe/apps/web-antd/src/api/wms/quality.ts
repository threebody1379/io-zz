/**
 * 质检任务（wms_quality_task）模块接口，对接 wms-server /wms/quality/**。
 * 约定：POST + JSON body。
 * 模型：任务只承载流程状态；每轮检验写 append-only 检验记录；不合格经处置记录推进。
 * 动作：judge 初检 / recheck 再检验 / dispose 处置申请 / execute 审批回写与执行。
 * 冻结数量真值在 wms_stock_freeze，任何动作均需回传任务 version 做 CAS。
 */
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';
import type {
  WmsQualityApprovalResult,
  WmsQualityCloseType,
  WmsQualityDispositionStatus,
  WmsQualityDispositionType,
  WmsQualityInspectionResult,
  WmsQualityInspectionType,
  WmsQualityResult,
  WmsQualitySourceType,
  WmsQualityTaskStatus,
} from './enums';
import type { WmsCoreStockChangeResult } from './stock';
import type { WmsCoreStockFreezeDTO } from './stock-freeze';
import type { WmsCoreStockRecordDTO } from './stock-record';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import {
  WMS_QUALITY_CLOSE_TYPE_OPTIONS,
  WMS_QUALITY_DISPOSITION_STATUS_OPTIONS,
  WMS_QUALITY_DISPOSITION_TYPE_OPTIONS,
  WMS_QUALITY_INSPECTION_RESULT_OPTIONS,
  WMS_QUALITY_INSPECTION_TYPE_OPTIONS,
  WMS_QUALITY_RESULT_OPTIONS,
  WMS_QUALITY_SOURCE_OPTIONS,
  WMS_QUALITY_STATUS_OPTIONS,
} from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/quality/web-options';

/** 一轮检验记录（append-only，结论与检验数量真值） */
export interface WmsQualityInspectionDTO extends BaseDTO {
  basis?: string;
  checkQty?: number;
  defectDesc?: string;
  dispositionId?: number;
  failQty?: number;
  freezeId?: number;
  inspector?: string;
  inspectTime?: string;
  predecessorId?: number;
  remark?: string;
  result?: WmsQualityInspectionResult;
  round?: number;
  sampleQty?: number;
  taskId?: number;
  type?: WmsQualityInspectionType;
}

/** 不合格处置记录（申请 / 审批回写 / 执行） */
export interface WmsQualityDispositionDTO extends BaseDTO {
  applicant?: string;
  applyTime?: string;
  approveRemark?: string;
  approveTime?: string;
  approvalResult?: WmsQualityApprovalResult;
  approver?: string;
  executor?: string;
  executeTime?: string;
  inspectionId?: number;
  qty?: number;
  reason?: string;
  relatedOrderNo?: string;
  resultInspectionId?: number;
  status?: WmsQualityDispositionStatus;
  taskId?: number;
  type?: WmsQualityDispositionType;
  version?: number;
}

/** 质检任务；detail 接口自动装配冻结单、流水、检验与处置记录 */
export interface WmsQualityTaskDTO extends BaseDTO {
  checkQty?: number;
  /** 结案方式（status=CLOSED 时有值） */
  closeType?: WmsQualityCloseType;
  code?: string;
  /** 当前生效冻结单 ID */
  freezeId?: number;
  freeze?: WmsCoreStockFreezeDTO;
  inspector?: string;
  inspectorId?: number;
  inspectTime?: string;
  lpnCode?: string;
  lpnId?: number;
  remark?: string;
  /** 最新一轮检验结论快照 */
  result?: WmsQualityResult;
  /** 当前检验轮次：0 未检 */
  round?: number;
  skuCode?: string;
  skuId?: number;
  skuName?: string;
  sourceId?: number;
  sourceNo?: string;
  sourceType?: WmsQualitySourceType;
  /** 流程状态 */
  status?: WmsQualityTaskStatus;
  stockRecords?: WmsCoreStockRecordDTO[];
  inspections?: WmsQualityInspectionDTO[];
  dispositions?: WmsQualityDispositionDTO[];
  warehouseName?: string;
  warehouseId?: number;
  version?: number;
}

/** 质检任务分页查询参数 */
export interface WmsQualityTaskQuery extends PageParams {
  closeType?: WmsQualityCloseType;
  code?: string;
  freezeId?: number;
  lpnId?: number;
  limitSize?: number;
  result?: WmsQualityResult;
  skuId?: number;
  sourceId?: number;
  sourceNo?: string;
  sourceType?: WmsQualitySourceType;
  sort?: string[];
  status?: WmsQualityTaskStatus;
  warehouseId?: number;
}

/** 质检任务新增 / 修改参数（仅业务字段 + 可选 id） */
export interface WmsQualityUpsertParams extends BaseUpsertParams {
  checkQty?: number;
  code?: string;
  lpnId?: number;
  remark?: string;
  skuCode?: string;
  skuId?: number;
  skuName?: string;
  sourceId?: number;
  sourceNo?: string;
  sourceType?: WmsQualitySourceType;
  updateNullFields?: string[];
  warehouseId?: number;
  version?: number;
}

/** 质检动作通用入参：各动作只消费自己需要的字段 */
export interface WmsQualityActionParams {
  approveRemark?: string;
  approvalResult?: WmsQualityApprovalResult;
  basis?: string;
  defectDesc?: string;
  dispositionId?: number;
  dispositionVersion?: number;
  failQty?: number;
  freezeVersion?: number;
  lpnVersion?: number;
  passQty?: number;
  qty?: number;
  reason?: string;
  relatedOrderNo?: string;
  remark?: string;
  /** 检验结论：PASS / FAIL / PARTIAL */
  result?: WmsQualityInspectionResult;
  sampleQty?: number;
  taskId: number;
  /** 处置类型（dispose 动作） */
  type?: WmsQualityDispositionType;
  version: number;
}

/** 质检动作统一出参 */
export interface WmsQualityActionResult {
  changes?: WmsCoreStockChangeResult[];
  disposition?: WmsQualityDispositionDTO;
  freeze?: WmsCoreStockFreezeDTO;
  inspection?: WmsQualityInspectionDTO;
  task?: WmsQualityTaskDTO;
}

/** 分页查询质检任务 */
export async function getWmsQualityPageApi(params: WmsQualityTaskQuery) {
  return requestClient.post<PageResult<WmsQualityTaskDTO>>(
    '/wms/quality/page',
    params,
  );
}

/** 质检任务列表（用于下拉等，默认最多 200 条） */
export async function getWmsQualityListApi(params?: WmsQualityTaskQuery) {
  return requestClient.post<WmsQualityTaskDTO[]>(
    '/wms/quality/list',
    params ?? {},
  );
}

/** 质检任务详情（装配冻结单、流水、检验与处置记录） */
export async function getWmsQualityDetailApi(id: number) {
  return requestClient.post<WmsQualityTaskDTO>('/wms/quality/detail', { id });
}

/** 新增 / 修改质检任务 */
export async function upsertWmsQualityApi(params: WmsQualityUpsertParams) {
  return requestClient.post<{ task: WmsQualityTaskDTO }>(
    '/wms/quality/upsert',
    params,
  );
}

/** 初检判定：PENDING → CLOSED(PASS) 或 HOLD(FAIL / PARTIAL) */
export async function judgeWmsQualityApi(params: WmsQualityActionParams) {
  return requestClient.post<WmsQualityActionResult>(
    '/wms/quality/judge',
    params,
  );
}

/** 再检验：复检 / 挑选 / 返工后复检，结论可为 PASS / PARTIAL / FAIL */
export async function recheckWmsQualityApi(params: WmsQualityActionParams) {
  return requestClient.post<WmsQualityActionResult>(
    '/wms/quality/recheck',
    params,
  );
}

/** 处置申请：HOLD → DISPOSING */
export async function disposeWmsQualityApi(params: WmsQualityActionParams) {
  return requestClient.post<WmsQualityActionResult>(
    '/wms/quality/dispose',
    params,
  );
}

/** 处置执行（含审批回写）：DISPOSING → HOLD 或 CLOSED */
export async function executeWmsQualityApi(params: WmsQualityActionParams) {
  return requestClient.post<WmsQualityActionResult>(
    '/wms/quality/execute',
    params,
  );
}

async function qualityWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

function optionGetter(
  key: keyof WebOptionGroup,
  fallback: WebOption[],
): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, qualityWebOptionsApi)
    .then((groups) => (groups[key]?.length ? groups[key] : fallback))
    .catch(() => fallback);
}

/** 质检来源下拉选项 */
export function getWmsQualitySourceOptions(): Promise<WebOption[]> {
  return optionGetter('sources', WMS_QUALITY_SOURCE_OPTIONS);
}

/** 质检最新结论下拉选项 */
export function getWmsQualityResultOptions(): Promise<WebOption[]> {
  return optionGetter('results', WMS_QUALITY_RESULT_OPTIONS);
}

/** 质检流程状态下拉选项 */
export function getWmsQualityStatusOptions(): Promise<WebOption[]> {
  return optionGetter('statuses', WMS_QUALITY_STATUS_OPTIONS);
}

/** 结案方式下拉选项 */
export function getWmsQualityCloseTypeOptions(): Promise<WebOption[]> {
  return optionGetter('closeTypes', WMS_QUALITY_CLOSE_TYPE_OPTIONS);
}

/** 检验结论下拉选项 */
export function getWmsQualityInspectionResultOptions(): Promise<WebOption[]> {
  return optionGetter('inspectionResults', WMS_QUALITY_INSPECTION_RESULT_OPTIONS);
}

/** 检验类型下拉选项 */
export function getWmsQualityInspectionTypeOptions(): Promise<WebOption[]> {
  return optionGetter('inspectionTypes', WMS_QUALITY_INSPECTION_TYPE_OPTIONS);
}

/** 处置类型下拉选项 */
export function getWmsQualityDispositionTypeOptions(): Promise<WebOption[]> {
  return optionGetter('dispositionTypes', WMS_QUALITY_DISPOSITION_TYPE_OPTIONS);
}

/** 处置状态下拉选项 */
export function getWmsQualityDispositionStatusOptions(): Promise<WebOption[]> {
  return optionGetter(
    'dispositionStatuses',
    WMS_QUALITY_DISPOSITION_STATUS_OPTIONS,
  );
}
