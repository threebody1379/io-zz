/**
 * 质检任务（wms_quality_task）模块接口，对接 wms-server /wms/quality/**。
 * 约定：POST + JSON body；任务只承载质检流程，冻结真值在 wms_stock_freeze。
 * 判定：PENDING → PASS / FAIL；FAIL 生成冻结单，FAIL → PASS 复检按冻结单剩余量解冻。
 * upsert 更新必须回传 version；审计字段由后端从登录上下文注入。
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
  WmsQualityResult,
  WmsQualitySourceType,
} from './enums';
import type { WmsCoreStockChangeResult } from './stock';
import type { WmsCoreStockFreezeDTO } from './stock-freeze';
import type { WmsCoreStockRecordDTO } from './stock-record';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import {
  WMS_QUALITY_RESULT_OPTIONS,
  WMS_QUALITY_SOURCE_OPTIONS,
} from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/quality/web-options';

/** 质检任务；detail 接口自动装配冻结单与执行流水 */
export interface WmsQualityTaskDTO extends BaseDTO {
  /** 待检数量 */
  checkQty?: number;
  /** 任务号（租户内唯一，创建后不可修改） */
  code?: string;
  /** 关联冻结单 ID（不合格时生成，解冻后保留追溯） */
  freezeId?: number;
  /** 当前生效冻结单（needFreeze=true 时装配） */
  freeze?: WmsCoreStockFreezeDTO;
  /** 质检人（写入时冗余快照） */
  inspector?: string;
  /** 质检人 ID */
  inspectorId?: number;
  /** 质检时间 */
  inspectTime?: string;
  /** LPN 号（冗余快照） */
  lpnCode?: string;
  /** LPN ID（在库抽检必填） */
  lpnId?: number;
  /** 备注 */
  remark?: string;
  /** 判定结果 */
  result?: WmsQualityResult;
  /** SKU 编码（冗余快照） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU 名称（冗余快照） */
  skuName?: string;
  /** 来源对象 ID（入库单 / LPN 等） */
  sourceId?: number;
  /** 来源单号（冗余快照） */
  sourceNo?: string;
  /** 质检来源 */
  sourceType?: WmsQualitySourceType;
  /** 执行流水（sourceType=QUALITY_TASK，append-only） */
  stockRecords?: WmsCoreStockRecordDTO[];
  /** 仓库名称（冗余快照） */
  warehouseName?: string;
  /** 仓库 ID */
  warehouseId?: number;
  /** 乐观锁版本号（编辑与判定均需回传） */
  version?: number;
}

/** 质检任务分页查询参数 */
export interface WmsQualityTaskQuery extends PageParams {
  /** 任务号（精确匹配） */
  code?: string;
  /** 关联冻结单 ID */
  freezeId?: number;
  /** LPN ID */
  lpnId?: number;
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** 判定结果 */
  result?: WmsQualityResult;
  /** SKU ID */
  skuId?: number;
  /** 来源对象 ID */
  sourceId?: number;
  /** 来源单号（精确匹配） */
  sourceNo?: string;
  /** 质检来源 */
  sourceType?: WmsQualitySourceType;
  /** 排序字段，格式如 id__DESC */
  sort?: string[];
  /** 仓库 ID */
  warehouseId?: number;
}

/** 质检任务新增 / 修改参数（仅业务字段 + 可选 id） */
export interface WmsQualityUpsertParams extends BaseUpsertParams {
  /** 待检数量（必须大于 0） */
  checkQty?: number;
  /** 任务号，留空由发号器生成 */
  code?: string;
  /** LPN ID，在库抽检必填 */
  lpnId?: number;
  /** 备注 */
  remark?: string;
  /** SKU 编码（冗余快照） */
  skuCode?: string;
  /** SKU ID（未绑定 LPN 时必填） */
  skuId?: number;
  /** SKU 名称（冗余快照） */
  skuName?: string;
  /** 来源对象 ID */
  sourceId?: number;
  /** 来源单号 */
  sourceNo?: string;
  /** 质检来源（新增必填） */
  sourceType?: WmsQualitySourceType;
  /** 显式置空字段，后端仅允许 lpnId / lpnCode / remark */
  updateNullFields?: string[];
  /** 仓库 ID（新增必填） */
  warehouseId?: number;
  /** 更新必传（列表 / 详情返回的版本号） */
  version?: number;
}

/** 质检判定参数：passed=true 合格，false 不合格（FAIL → PASS 表示复检） */
export interface WmsQualityJudgeParams {
  /** 冻结单期望版本，复检合格解冻时回传 */
  freezeVersion?: number;
  /** LPN 期望版本，首次判定不合格冻结时回传 */
  lpnVersion?: number;
  /** 备注 */
  remark?: string;
  /** true=合格；false=不合格 */
  passed: boolean;
  /** 质检任务 ID */
  taskId: number;
  /** 任务版本号（列表 / 详情返回） */
  version: number;
}

/** 判定动作统一出参：推进后的任务、本次冻结单与库存动作返回 */
export interface WmsQualityJudgeResult {
  /** 库存动作返回（冻结 / 解冻） */
  changes?: WmsCoreStockChangeResult[];
  /** 本次涉及的冻结单当前态 */
  freeze?: WmsCoreStockFreezeDTO;
  /** 推进后的质检任务 */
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

/** 质检任务详情（自动装配冻结单与执行流水） */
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

/** 判定 / 复检：PENDING → PASS / FAIL，FAIL → PASS 自动解冻 */
export async function judgeWmsQualityApi(params: WmsQualityJudgeParams) {
  return requestClient.post<WmsQualityJudgeResult>(
    '/wms/quality/judge',
    params,
  );
}

async function qualityWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 质检来源下拉选项 */
export function getWmsQualitySourceOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, qualityWebOptionsApi)
    .then((groups) =>
      groups.sources?.length ? groups.sources : WMS_QUALITY_SOURCE_OPTIONS,
    )
    .catch(() => WMS_QUALITY_SOURCE_OPTIONS);
}

/** 质检判定结果下拉选项 */
export function getWmsQualityResultOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, qualityWebOptionsApi)
    .then((groups) =>
      groups.results?.length ? groups.results : WMS_QUALITY_RESULT_OPTIONS,
    )
    .catch(() => WMS_QUALITY_RESULT_OPTIONS);
}
