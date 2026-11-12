import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/**
 * 发号器（Seqno）模块接口
 * @description 对接 infra-server /seqno/**（基础设施域，代理前缀 /api/infra）：
 * - 场景（seqno_scene）定义编码规则：pattern 模板，或兼容模式 prefix + datePattern + seqLength
 * - 场景 owner 为归属后端服务名数组，下拉选项来自 /be/server/list（注册中心服务列表）
 * - 模板段：date / seq / param / code / prefix / check / random（web-options 下发 segmentTypes）
 * - /seqno/list 支持 needSample（示例编码预览）、needLogs（附带流水）、params（模板变量）
 * - /seqno/generate 为原子批量发号，返回 codes，调用方一般一次拉取一批并在本地缓存
 * - 无独立流水接口，流水通过场景 list/detail 的 needLogs 附带返回
 */

/** 启用状态（对应后端 EnableEnum） */
export type SeqnoStatus = 'DISABLE' | 'ENABLE';

/** 重置周期（对应后端 SeqnoScene.ResetType） */
export type SeqnoResetType = 'DAILY' | 'MONTHLY' | 'NONE' | 'YEARLY';

/** 重置周期内置选项（web-options 不可用时兜底） */
export const SEQNO_RESET_TYPE_OPTIONS: WebOption[] = [
  { code: 'NONE', name: '不重置' },
  { code: 'DAILY', name: '按日重置' },
  { code: 'MONTHLY', name: '按月重置' },
  { code: 'YEARLY', name: '按年重置' },
];

/** 段类型中文说明（web-options 只返回类型名，前端补充文案） */
const SEQNO_SEGMENT_TEXT: Record<string, string> = {
  check: '校验位（mod11 / luhn）',
  code: '场景编码',
  date: '日期（可带格式，如 ${date:yyyyMMdd}）',
  param: '业务参数（如 ${param:channel}）',
  prefix: '前缀',
  random: '随机位（防遍历）',
  seq: '流水号（位数/进制）',
};

/** 段类型内置选项（web-options 不可用时兜底） */
export const SEQNO_SEGMENT_TYPE_OPTIONS: WebOption[] = Object.entries(
  SEQNO_SEGMENT_TEXT,
).map(([code, name]) => ({ code, name }));

/** web-options 缓存路径（同路径全局只请求一次） */
const SEQNO_OPTIONS_PATH = '/infra/seqno/web-options';

/** 字典：statuses / resetTypes / segmentTypes */
async function seqnoWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(SEQNO_OPTIONS_PATH);
}

/** 启用状态下拉选项 */
export function getSeqnoStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SEQNO_OPTIONS_PATH, seqnoWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 重置周期下拉选项 */
export function getSeqnoResetTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SEQNO_OPTIONS_PATH, seqnoWebOptionsApi)
    .then((groups) =>
      groups.resetTypes?.length ? groups.resetTypes : SEQNO_RESET_TYPE_OPTIONS,
    )
    .catch(() => SEQNO_RESET_TYPE_OPTIONS);
}

/** 可用模板段类型（后端新增段策略后自动出现） */
export function getSeqnoSegmentTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SEQNO_OPTIONS_PATH, seqnoWebOptionsApi)
    .then((groups) =>
      groups.segmentTypes?.length
        ? groups.segmentTypes.map((item) => ({
            code: item.code,
            name: SEQNO_SEGMENT_TEXT[item.code] ?? item.name ?? item.code,
          }))
        : SEQNO_SEGMENT_TYPE_OPTIONS,
    )
    .catch(() => SEQNO_SEGMENT_TYPE_OPTIONS);
}

/** 发号流水（append-only，随场景 needLogs 返回） */
export interface SeqnoLogDTO extends BaseDTO {
  /** 周期键 / 业务日期串 */
  bizDate?: string;
  /** 生成的完整编码 */
  generatedCode?: string;
  /** 关联场景 ID */
  sceneId?: number;
  /** 本次流水值 */
  seqValue?: number;
}

/** 发号场景 DTO */
export interface SeqnoSceneDTO extends BaseDTO {
  /** 场景编码（全局唯一，其它服务按此取号） */
  code?: string;
  /** 当前流水值（下一次发号取值） */
  currentValue?: number;
  /** 兼容模式日期格式 */
  datePattern?: string;
  /** 最近一次发号的周期键 */
  lastIssueDate?: string;
  /** needLogs=true 时回填的流水 */
  logs?: SeqnoLogDTO[];
  /** 场景名称 */
  name?: string;
  /** 归属服务名数组（后端服务名） */
  owner?: string[];
  /** 编码模板；为空走兼容模式 */
  pattern?: string;
  /** 兼容模式前缀（模板里也可用 ${prefix}） */
  prefix?: string;
  /** 重置周期 */
  resetType?: SeqnoResetType;
  /** 备注 */
  remark?: string;
  /** needSample=true 时回填的示例编码 */
  sample?: string;
  /** 流水位数 */
  seqLength?: number;
  /** 流水起始值 */
  seqStart?: number;
  /** 状态 */
  status?: SeqnoStatus;
  /** 步长 */
  step?: number;
}

/** 模板变量（${param:key} 渲染，不参与流水计数） */
export type SeqnoParams = Record<string, unknown>;

/** 场景分页查询条件 */
export interface SeqnoScenePageQuery extends PageParams {
  /** 场景编码（精确） */
  code?: string;
  /** 附带流水 */
  needLogs?: boolean;
  /** 附带示例编码 */
  needSample?: boolean;
  /** 名称模糊匹配 */
  nameLike?: string;
  /** 归属服务（精确，过滤 owner 数组包含该服务的场景） */
  owner?: string;
  /** 模板变量，供示例编码预览 */
  params?: SeqnoParams;
  /** 重置周期（精确） */
  resetType?: SeqnoResetType;
  /** 状态（精确） */
  status?: SeqnoStatus;
}

/** 场景列表查询条件 */
export interface SeqnoSceneListQuery {
  code?: string;
  ids?: number[];
  limitSize?: number;
  needLogs?: boolean;
  needSample?: boolean;
  owner?: string;
  params?: SeqnoParams;
  status?: SeqnoStatus;
}

/** 详情查询条件（后端 detail 复用 ListReq，可附带预览与流水） */
export interface SeqnoSceneDetailQuery {
  id: number;
  needLogs?: boolean;
  needSample?: boolean;
  params?: SeqnoParams;
}

/** 新增/修改参数（审计字段与运行时状态由后端维护，前端不传） */
export interface SeqnoSceneUpsertParams extends BaseUpsertParams {
  code: string;
  datePattern?: string;
  name: string;
  owner?: string[];
  pattern?: string;
  prefix?: string;
  remark?: string;
  resetType?: SeqnoResetType;
  seqLength?: number;
  seqStart?: number;
  status?: SeqnoStatus;
  step?: number;
}

/** 批量发号请求 */
export interface SeqnoGenerateReq {
  /** 一次性获取的编码个数（>=1，<=1000） */
  count: number;
  /** 模板变量 */
  params?: SeqnoParams;
  /** 场景编码 */
  sceneCode: string;
}

/** 批量发号响应 */
export interface SeqnoGenerateResp {
  /** 发号时的周期键 */
  bizDate?: string;
  /** 本批生成的编码（数量 = count） */
  codes?: string[];
  /** 场景编码 */
  sceneCode?: string;
  /** 本批第一条的流水值 */
  seqValue?: number;
}

/** 场景分页查询 */
export async function getSeqnoScenePageApi(params: SeqnoScenePageQuery) {
  return requestClient.post<PageResult<SeqnoSceneDTO>>('/infra/seqno/page', params);
}

/** 场景列表（不分页，供场景下拉等使用） */
export async function getSeqnoSceneListApi(params?: SeqnoSceneListQuery) {
  return requestClient.post<SeqnoSceneDTO[]>('/infra/seqno/list', params ?? {});
}

/** 场景详情（可附带示例编码与流水） */
export async function getSeqnoSceneDetailApi(params: SeqnoSceneDetailQuery) {
  return requestClient.post<SeqnoSceneDTO>('/infra/seqno/detail', params);
}

/** 新增/修改场景（幂等 upsert） */
export async function upsertSeqnoSceneApi(params: SeqnoSceneUpsertParams) {
  return requestClient.post<{ scene: SeqnoSceneDTO }>('/infra/seqno/upsert', params);
}

/** 原子批量发号（调用方一般一次拉取一批并在本地缓存） */
export async function generateSeqnoApi(params: SeqnoGenerateReq) {
  return requestClient.post<SeqnoGenerateResp>('/infra/seqno/generate', params);
}

/** 场景下拉选项（code → name） */
export async function getSeqnoSceneOptions(): Promise<WebOption[]> {
  const list = await getSeqnoSceneListApi({ limitSize: 200 });
  return (list ?? [])
    .map((item) => ({
      code: item.code ?? '',
      name: item.name ? `${item.name}（${item.code ?? ''}）` : (item.code ?? ''),
    }))
    .filter((item) => Boolean(item.code));
}
