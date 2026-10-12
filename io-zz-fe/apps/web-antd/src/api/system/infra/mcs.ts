import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';
import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 消息中心（MCS）模块接口
 * @description 对接 infra-server /mcs-rule/**、/mcs-msg/**、/mcs-msg-log/**（基础设施域，代理前缀 /api/infra）：
 * 本文件聚合三个子域——规则（rule）/ 消息记录（msg）/ 渠道推送日志（msg-log）：
 * - 规则 = 消息模板 + 渠道开关，业务方发送消息时按 code 定位规则（如 ORDER_SHIPPED）
 * - 消息记录：发给某个用户的一条消息实例（站内信收件箱即此表，按 userId 归属）
 * - 渠道推送日志：每条消息在每个推送渠道（SMS/INBOX）上的投递明细
 * - upsert 为幂等新增/修改：带 id 即更新、不带即新增；审计字段由后端注入，前端不传
 */

/* ============================ 消息推送规则（mcs/rule） ============================ */

/**
 * 消息推送规则（McsRule）模块接口
 * @description 对接 infra-server /mcs-rule/**（基础设施域，代理前缀 /api/infra）：
 * - 消息规则 = 消息模板 + 渠道开关，业务方发送消息时按 code 定位规则（如 ORDER_SHIPPED）
 * - code 规则编码唯一、name 规则名称、title 标题模板、templateContent 内容模板
 *   （模板支持 ${param} 占位，发送时以 params 渲染）、items 渠道配置、status 规则总开关
 * - items 为渠道配置数组（每种推送渠道一行）：pushType(SMS 短信 / INBOX 站内信) +
 *   ruleCode 渠道侧规则码（短信模板编码等，站内信可空）+ status 渠道开关(ENABLE/DISABLE)
 * - 接口只暴露 page / list / detail / upsert / web-options（返回 pushTypes/statuses/features）
 * - 全部 POST + JSON body；新增/编辑走幂等 upsert（带 id 更新，不带新增）
 * - 审计字段（creator/createTime/modifier/modifyTime 等）由后端注入，前端新增/编辑不传
 */

/** 推送渠道（对应后端 McsRule.PushType） */
export type McsPushType = 'INBOX' | 'SMS';

/** 渠道配置项（McsRule.RuleItem，JSON 数组整存整取） */
export interface McsRuleItem {
  /** 推送渠道 */
  pushType?: McsPushType;
  /** 渠道侧规则码：如短信模板编码、渠道场景码；站内信可空 */
  ruleCode?: string;
  /** 渠道开关 */
  status?: EnableStatus;
}

/** 消息推送规则 DTO */
export interface McsRuleDTO extends BaseDTO {
  /** 规则编码（唯一键，发送消息时按 code 定位规则） */
  code?: string;
  /** 规则名称（管理端展示用） */
  name?: string;
  /** 消息标题模板，支持 ${param} 占位 */
  title?: string;
  /** 消息内容模板，支持 ${param} 占位 */
  templateContent?: string;
  /** 渠道配置：每种推送类型一行（渠道 + 渠道侧规则码 + 渠道开关） */
  items?: McsRuleItem[];
  /** 规则总开关：DISABLE 时禁止按此规则发送 */
  status?: EnableStatus;
}

/** 规则分页查询条件 */
export interface McsRulePageQuery extends PageParams {
  /** 规则名称（模糊） */
  nameLike?: string;
  /** 规则编码（精确） */
  code?: string;
  /** 规则总开关（ENABLE / DISABLE） */
  status?: EnableStatus;
}

/** 规则列表查询条件（不分页，供下拉/名称反查） */
export interface McsRuleListQuery {
  /** 规则编码（精确） */
  code?: string;
  /** 规则名称（模糊） */
  nameLike?: string;
  /** 规则总开关 */
  status?: EnableStatus;
  /** 返回条数上限（后端默认 200） */
  limitSize?: number;
}

/** 新增/修改规则参数 */
export interface McsRuleUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 规则名称 */
  name: string;
  /** 规则编码（唯一；新增必填，创建后建议不可变更） */
  code: string;
  /** 消息标题模板（支持 ${param} 占位） */
  title?: string;
  /** 消息内容模板（支持 ${param} 占位） */
  templateContent?: string;
  /** 渠道配置数组（整存整取；空数组表示清空渠道配置） */
  items?: McsRuleItem[];
  /** 规则总开关，缺省默认启用 */
  status?: EnableStatus;
}

/** 内置推送渠道选项（与后端 PushType desc 对齐，web-options 不可用时兜底） */
export const MCS_PUSH_TYPE_OPTIONS: WebOption[] = [
  { code: 'SMS', name: '短信' },
  { code: 'INBOX', name: '站内信' },
];

/** web-options 缓存路径（同路径全局只请求一次） */
const MCS_RULE_OPTIONS_PATH = '/infra/mcs-rule/web-options';

/**
 * 规则字典（web-options）
 * @description POST /mcs-rule/web-options，返回分组：pushTypes/statuses/features
 */
async function mcsRuleWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(MCS_RULE_OPTIONS_PATH);
}

/** 推送渠道下拉选项 */
export function getMcsPushTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(MCS_RULE_OPTIONS_PATH, mcsRuleWebOptionsApi)
    .then((groups) =>
      groups.pushTypes?.length ? groups.pushTypes : MCS_PUSH_TYPE_OPTIONS,
    )
    .catch(() => MCS_PUSH_TYPE_OPTIONS);
}

/** 规则状态下拉选项（EnableEnum：启用/禁用） */
export function getMcsRuleStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(MCS_RULE_OPTIONS_PATH, mcsRuleWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 规则分页查询（POST /mcs-rule/page） */
export async function getMcsRulePageApi(params: McsRulePageQuery) {
  return requestClient.post<PageResult<McsRuleDTO>>('/infra/mcs-rule/page', params);
}

/** 规则列表查询（POST /mcs-rule/list，不分页） */
export async function getMcsRuleListApi(params?: McsRuleListQuery) {
  return requestClient.post<McsRuleDTO[]>('/infra/mcs-rule/list', params ?? {});
}

/** 规则详情（POST /mcs-rule/detail） */
export async function getMcsRuleDetailApi(id: number) {
  return requestClient.post<McsRuleDTO>('/infra/mcs-rule/detail', { id });
}

/** 规则新增/修改（POST /mcs-rule/upsert，幂等：带 id 更新，不带新增） */
export async function upsertMcsRuleApi(params: McsRuleUpsertParams) {
  return requestClient.post<{ rule: McsRuleDTO }>('/infra/mcs-rule/upsert', params);
}

/* ============================ 消息记录（mcs/msg） ============================ */

/**
 * 消息记录（McsMsg）模块接口
 * @description 对接 infra-server /mcs-msg/**（基础设施域，代理前缀 /api/infra）：
 * - 消息记录：发给某个用户的一条消息实例（站内信收件箱即此表，按 userId 归属）
 * - 业务字段：mcsRuleId 来源规则（空为直发）、userId 收件人、title 标题快照、
 *   content 正文快照、params 渲染参数留档、bizType 业务分类、bizNo 业务单号、
 *   status 投递状态（PENDING 待投递 / DONE 渠道处理完成）
 * - 渠道推送明细在 logs（McsMsgLog，每渠道一行）：pushType(SMS/INBOX)、pushTime、
 *   status(PENDING/PUSHED/CONFIRMED/FAILED)、confirmTime；查询传 needLogs=true 回填
 * - upsert 即管理端"发送一条消息"：带 mcsRuleId 按规则渲染 title/content 并多渠道投递
 *   （缺省 title/content 用规则模板 + params 渲染）；不带 mcsRuleId 为直发，
 *   title/content 必填且仅站内信。列表/详情需传 needLogs=true 查看推送日志
 * - 全部 POST + JSON body；审计字段由后端注入，前端新增/编辑不传
 */

/** 消息投递处理状态（对应后端 McsMsg.Status） */
export type McsMsgStatus = 'DONE' | 'PENDING';

/** 渠道推送日志状态（对应后端 McsMsgLog.Status） */
export type McsMsgLogStatus = 'CONFIRMED' | 'FAILED' | 'PENDING' | 'PUSHED';

/** 渠道推送日志（McsMsgLog，needLogs=true 时随消息返回） */
export interface McsMsgLog extends BaseDTO {
  /** 所属消息 ID */
  mcsMsgId?: number;
  /** 来源消息规则 ID（快照冗余） */
  mcsRuleId?: number;
  /** 收件人（快照冗余） */
  userId?: number;
  /** 推送渠道 */
  pushType?: McsPushType;
  /** 实际推送成功时间 */
  pushTime?: string;
  /** 渠道状态 */
  status?: McsMsgLogStatus;
  /** 确认时间（站内信为用户已读时间，外部渠道为回执确认时间） */
  confirmTime?: string;
}

/** 消息记录 DTO */
export interface McsMsgDTO extends BaseDTO {
  /** 来源消息规则（mcs_rule.id）；空为直发消息 */
  mcsRuleId?: number;
  /** 收件人 */
  userId?: number;
  /** 标题（发送时渲染后的快照） */
  title?: string;
  /** 模板渲染参数（留档，便于追溯与重发） */
  params?: null | Record<string, unknown>;
  /** 正文（发送时渲染后的快照） */
  content?: string;
  /** 业务分类（如 ANNOUNCE / ORDER / SYSTEM） */
  bizType?: string;
  /** 业务单据号（同一业务可带同一 bizNo 用于幂等/追溯） */
  bizNo?: string;
  /** 投递处理状态（PENDING 待投递 / DONE 渠道处理完成） */
  status?: McsMsgStatus;
  /** 全渠道推送日志（needLogs=true 时返回） */
  logs?: McsMsgLog[];
}

/** 消息记录分页查询条件 */
export interface McsMsgPageQuery extends PageParams {
  /** 主键 ID（精确） */
  id?: number;
  /** 主键 ID 集合（IN 查询） */
  ids?: number[];
  /** 来源规则 ID（精确） */
  mcsRuleId?: number;
  /** 收件人 ID（精确） */
  userId?: number;
  /** 标题（模糊） */
  titleLike?: string;
  /** 业务类型 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 返回每条消息的全渠道推送日志（管理端查看推送明细） */
  needLogs?: boolean;
}

/** 发送消息 / 消息修正参数（对应后端 UpsertReq） */
export interface McsMsgUpsertParams {
  /** 编辑修正时传消息 ID；发送（新增）不传 */
  id?: number;
  /** 来源消息规则 ID：非空按规则渲染并多渠道投递；为空则直发（仅站内信） */
  mcsRuleId?: number;
  /** 收件人（发送必填） */
  userId?: number;
  /** 标题：按规则发送且留空时用规则模板 + params 渲染 */
  title?: string;
  /** 正文：按规则发送且留空时用规则模板 + params 渲染；直发时必填 */
  content?: string;
  /** 模板渲染参数（占位符 -> 值） */
  params?: Record<string, unknown>;
  /** 业务分类 */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
}

/** 内置消息状态选项（与后端 McsMsg.Status desc 对齐） */
export const MCS_MSG_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待投递' },
  { code: 'DONE', name: '处理完成' },
];

/** 内置渠道日志状态选项（与后端 McsMsgLog.Status desc 对齐） */
export const MCS_MSG_LOG_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待推送' },
  { code: 'PUSHED', name: '已发送' },
  { code: 'CONFIRMED', name: '已确认' },
  { code: 'FAILED', name: '已失败' },
];

/** 消息记录分页查询（needLogs=true 回填渠道推送日志） */
export async function getMcsMsgPageApi(params: McsMsgPageQuery) {
  return requestClient.post<PageResult<McsMsgDTO>>('/infra/mcs-msg/page', {
    ...params,
    needLogs: true,
  });
}

/** 消息记录详情（needLogs=true 回填渠道推送日志） */
export async function getMcsMsgDetailApi(id: number) {
  return requestClient.post<McsMsgDTO>('/infra/mcs-msg/detail', {
    id,
    needLogs: true,
  });
}

/** 发送消息 / 修正消息内容（POST /mcs-msg/upsert） */
export async function upsertMcsMsgApi(params: McsMsgUpsertParams) {
  return requestClient.post<{ msg: McsMsgDTO }>('/infra/mcs-msg/upsert', params);
}

/** 消息状态下拉选项（内置兜底） */
export function getMcsMsgStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(MCS_MSG_STATUS_OPTIONS);
}

/* ============================ 消息推送日志（mcs/msg-log） ============================ */

/**
 * 消息推送日志（McsMsgLog）模块接口
 * @description 对接 infra-server /mcs-msg-log/**（基础设施域，代理前缀 /api/infra）：
 * - 每条 McsMsgLog 记录一条 McsMsg 在某个推送渠道上的投递情况
 * - 关键字段：mcsMsgId 所属消息、pushType(SMS/INBOX)、status(PENDING/PUSHED/CONFIRMED/FAILED)、
 *   pushTime 推送时间、confirmTime 确认时间（站内信为用户已读时间）
 * - 列表/分页查询按 mcsMsgId 过滤属于某个消息的全部渠道日志；upsert 用于管理端手动修正或
 *   标记已读（传 id + status/confirmTime）
 * - 全部 POST + JSON body；审计字段由后端注入，前端不传
 */

/** 渠道日志列表查询条件 */
export interface McsMsgLogListQuery {
  /** 所属消息 ID（精确） */
  mcsMsgId?: number;
  /** 收件人 ID（精确） */
  userId?: number;
  /** 推送渠道 */
  pushType?: string;
  /** 渠道状态 */
  status?: McsMsgLogStatus;
  /** 返回条数上限（后端默认 200） */
  limitSize?: number;
  /** 仅当前登录用户可见（后端从上下文取 userId，忽略前端传入的 userId） */
  onlyMine?: boolean;
  /** onlyMine 模式下，排除已读（status === CONFIRMED）的日志 */
  onlyUnviewed?: boolean;
}

/** 渠道日志分页查询条件 */
export interface McsMsgLogPageQuery extends PageParams {
  /** 所属消息 ID（精确） */
  mcsMsgId?: number;
  /** 收件人 ID（精确） */
  userId?: number;
  /** 推送渠道 */
  pushType?: string;
  /** 渠道状态 */
  status?: McsMsgLogStatus;
}

/** 新增/修改渠道日志参数 */
export interface McsMsgLogUpsertParams {
  /** 修改时传日志 ID；新增不传 */
  id?: number;
  /** 所属消息 ID（新增必填） */
  mcsMsgId?: number;
  /** 来源消息规则 ID（快照冗余） */
  mcsRuleId?: number;
  /** 收件人（快照冗余） */
  userId?: number;
  /** 推送渠道 */
  pushType?: string;
  /** 实际推送时间 */
  pushTime?: string;
  /** 渠道状态 */
  status?: McsMsgLogStatus;
  /** 确认时间（标记已读时设为当前时间，ISO 格式） */
  confirmTime?: string;
}

/** web-options 缓存路径（同路径全局只请求一次） */
const MCS_MSG_LOG_OPTIONS_PATH = '/infra/mcs-msg-log/web-options';

/**
 * 渠道日志字典（web-options）
 * @description POST /mcs-msg-log/web-options，返回分组（如 statuses / pushTypes）
 */
async function mcsMsgLogWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(MCS_MSG_LOG_OPTIONS_PATH);
}

/** 渠道日志状态下拉选项（优先后端字典，内置兜底） */
export function getMcsMsgLogStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(MCS_MSG_LOG_OPTIONS_PATH, mcsMsgLogWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : [
        { code: 'PENDING', name: '待推送' },
        { code: 'PUSHED', name: '已发送' },
        { code: 'CONFIRMED', name: '已确认' },
        { code: 'FAILED', name: '已失败' },
      ],
    )
    .catch(() => [
      { code: 'PENDING', name: '待推送' },
      { code: 'PUSHED', name: '已发送' },
      { code: 'CONFIRMED', name: '已确认' },
      { code: 'FAILED', name: '已失败' },
    ]);
}

/** 渠道日志列表查询（POST /mcs-msg-log/list，不分页） */
export async function getMcsMsgLogListApi(params?: McsMsgLogListQuery) {
  return requestClient.post<McsMsgLog[]>(
    '/infra/mcs-msg-log/list',
    params ?? {},
  );
}

/** 渠道日志分页查询（POST /mcs-msg-log/page） */
export async function getMcsMsgLogPageApi(params: McsMsgLogPageQuery) {
  return requestClient.post<PageResult<McsMsgLog>>('/infra/mcs-msg-log/page', params);
}

/** 渠道日志详情（POST /mcs-msg-log/detail） */
export async function getMcsMsgLogDetailApi(id: number) {
  return requestClient.post<McsMsgLog>('/infra/mcs-msg-log/detail', { id });
}

/** 渠道日志新增/修改（POST /mcs-msg-log/upsert，幂等：带 id 更新，不带新增） */
export async function upsertMcsMsgLogApi(params: McsMsgLogUpsertParams) {
  return requestClient.post<{ log: McsMsgLog }>('/infra/mcs-msg-log/upsert', params);
}
