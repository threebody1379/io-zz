import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../../common';

/**
 * 公告（Announce）模块接口
 * @description 对接 infra-server /announce/**（基础设施域，代理前缀 /api/infra）：
 * - 全部 POST + JSON body；新增/编辑走幂等 upsert（带 id 更新，不带新增）
 * - 通用查询/保存复用了泛型基类（PageReq/UpsertReq 含 name/code/type 等短信字段），
 *   属 OpenAPI 代码生成失真；**真实业务字段以 AnnounceDTO 为准**：
 *   title / content / status(DRAFT,PUBLISHED,CANCELLED) / scope(ALL,ORG,USER) /
 *   publishTime / expireTime / priority / features(TOP,POPUP) / scopeIds
 * - 审计字段（creator/createTime/modifier/modifyTime 等）由后端注入，前端新增/编辑不传
 * @note 查询与 upsert 字段名据此推断，若与后端实际接收字段不一致（如模糊搜索字段命名），
 *   以后端 Controller 参数为准对齐即可（接口均为 POST 透传 body）
 */
export type AnnounceStatus = 'DRAFT' | 'PUBLISHED' | 'CANCELLED';
export type AnnounceScope = 'ALL' | 'ORG' | 'USER';
export type AnnounceFeature = 'TOP' | 'POPUP';

/** 公告查看日志 */
export interface AnnounceViewLog extends BaseDTO {
  /** 公告 ID */
  announceId?: number;
  /** 查看用户 ID */
  userId?: number;
  /** 查看时间 */
  viewTime?: string;
}

/** 公告实体/DTO */
export interface AnnounceDTO extends BaseDTO {
  /** 业务类型（自由编码，用于前端分组展示，如 NOTICE/ACTIVITY） */
  bizType?: string;
  /** 公告标题 */
  title?: string;
  /** 公告内容（富文本/纯文本） */
  content?: string;
  /** 公告状态 */
  status?: AnnounceStatus;
  /** 发布时间 */
  publishTime?: string;
  /** 过期时间（留空表示长期有效） */
  expireTime?: string;
  /** 优先级（数值越大越靠前，默认 0） */
  priority?: number;
  /** 可见范围 */
  scope?: AnnounceScope;
  /** 可见范围对应 ID 列表（scope=ORG 时为机构 ID；scope=USER 时为用户 ID） */
  scopeIds?: number[];
  /** 当前操作人是否已读 */
  viewed?: boolean;
  /** 查看次数 */
  viewCount?: number;
  /** 查看日志列表 */
  viewLogs?: AnnounceViewLog[];
  /** 特性标签：TOP 置顶、POPUP 弹窗 */
  features?: AnnounceFeature[];
}

/** 公告分页查询条件（基于 AnnounceDTO 业务字段，字段名以后端 Controller 为准） */
export interface AnnouncePageQuery extends PageParams {
  /** 业务类型 */
  bizType?: string;
  /** 标题模糊匹配 */
  titleLike?: string;
  /** 状态（DRAFT / PUBLISHED / CANCELLED） */
  status?: AnnounceStatus;
  /** 可见范围（ALL / ORG / USER） */
  scope?: AnnounceScope;
  /**
   * 仅我可见：已发布且在有效期内、命中可见范围（scope + scopeIds 命中当前用户/部门）。
   * 为 true 时忽略 status/scope 等值过滤，改由后端构建可见性条件
   */
  onlyMine?: boolean;
  /** 仅我可见模式下，排除已读公告 */
  onlyUnviewed?: boolean;
}

/** 公告列表查询条件（/announce/list，仅我可见模式） */
export interface AnnounceListQuery {
  /** 仅我可见：已发布且在有效期内、命中可见范围 */
  onlyMine?: boolean;
  /** 仅我可见模式下，排除已读公告 */
  onlyUnviewed?: boolean;
}

/** 公告新增/修改参数（业务字段 + 可选 id；不含任何审计字段） */
export interface AnnounceUpsertParams extends BaseUpsertParams {
  /** 业务类型 */
  bizType?: string;
  /** 公告标题 */
  title?: string;
  /** 公告内容 */
  content?: string;
  /** 状态（DRAFT / PUBLISHED / CANCELLED） */
  status?: AnnounceStatus;
  /** 发布时间（yyyy-MM-dd HH:mm:ss） */
  publishTime?: string;
  /** 过期时间（yyyy-MM-dd HH:mm:ss，留空长期有效） */
  expireTime?: string;
  /** 优先级（默认 0） */
  priority?: number;
  /** 可见范围（ALL / ORG / USER） */
  scope?: AnnounceScope;
  /** 可见范围 ID 列表（scope=ALL 时忽略） */
  scopeIds?: number[];
  /** 特性标签（TOP/POPUP） */
  features?: AnnounceFeature[];
}

/** 状态/范围/特性内置字典（web-options 不可用时兜底，与 AnnounceDTO 枚举对齐） */
export const ANNOUNCE_STATUS_OPTIONS: WebOption[] = [
  { code: 'DRAFT', name: '草稿' },
  { code: 'PUBLISHED', name: '已发布' },
  { code: 'CANCELLED', name: '已取消' },
];

export const ANNOUNCE_SCOPE_OPTIONS: WebOption[] = [
  { code: 'ALL', name: '全部用户' },
  { code: 'ORG', name: '指定机构' },
  { code: 'USER', name: '指定用户' },
];

export const ANNOUNCE_FEATURE_OPTIONS: WebOption[] = [
  { code: 'TOP', name: '置顶' },
  { code: 'POPUP', name: '弹窗' },
];

/** web-options 缓存路径（同路径全局只请求一次） */
const ANNOUNCE_OPTIONS_PATH = '/infra/announce/web-options';

/**
 * 公告字典（web-options）
 * @description POST /announce/web-options，返回分组选项（status/scope/features 等）；
 * 命中分组用后端值，否则用内置字典兜底
 */
async function announceWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(ANNOUNCE_OPTIONS_PATH, {});
}

/** 公告状态下拉选项 */
export function getAnnounceStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ANNOUNCE_OPTIONS_PATH, announceWebOptionsApi)
    .then((groups) =>
      groups.status?.length ? groups.status : ANNOUNCE_STATUS_OPTIONS,
    )
    .catch(() => ANNOUNCE_STATUS_OPTIONS);
}

/** 公告可见范围下拉选项 */
export function getAnnounceScopeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ANNOUNCE_OPTIONS_PATH, announceWebOptionsApi)
    .then((groups) =>
      groups.scope?.length ? groups.scope : ANNOUNCE_SCOPE_OPTIONS,
    )
    .catch(() => ANNOUNCE_SCOPE_OPTIONS);
}

/** 公告特性标签下拉选项 */
export function getAnnounceFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ANNOUNCE_OPTIONS_PATH, announceWebOptionsApi)
    .then((groups) =>
      groups.features?.length ? groups.features : ANNOUNCE_FEATURE_OPTIONS,
    )
    .catch(() => ANNOUNCE_FEATURE_OPTIONS);
}

/** 公告分页查询（POST /announce/page） */
export async function getAnnouncePageApi(params: AnnouncePageQuery) {
  return requestClient.post<PageResult<AnnounceDTO>>(
    '/infra/announce/page',
    params,
  );
}

/** 公告列表查询（POST /announce/list） */
export async function getAnnounceListApi(params?: AnnounceListQuery) {
  return requestClient.post<AnnounceDTO[]>(
    '/infra/announce/list',
    params ?? {},
  );
}

type AnnounceStreamListener = () => void;

const announceStreamListeners = new Set<AnnounceStreamListener>();
let abortAnnounceStream: (() => void) | undefined;
let announceReconnectTimer: ReturnType<typeof setTimeout> | undefined;
let announceStreamConnecting = false;
let announceRetryCount = 0;

/** 按 SSE 帧分隔符（LF / CRLF）拆帧，跨 chunk 的半帧留存到下一次 */
function splitSseFrames(buffer: string): { frames: string[]; rest: string } {
  const frames: string[] = [];
  let rest = buffer;
  for (;;) {
    const lfIndex = rest.indexOf('\n\n');
    const crlfIndex = rest.indexOf('\r\n\r\n');
    let index: number;
    let separatorLength: number;
    if (crlfIndex >= 0 && (lfIndex < 0 || crlfIndex < lfIndex)) {
      index = crlfIndex;
      separatorLength = 4;
    } else if (lfIndex >= 0) {
      index = lfIndex;
      separatorLength = 2;
    } else {
      break;
    }
    frames.push(rest.slice(0, index));
    rest = rest.slice(index + separatorLength);
  }
  return { frames, rest };
}

/** 复用 requestClient 的请求拦截器注入鉴权头，避免在这里直接读 token 存储 */
async function buildAnnounceSseHeaders() {
  const axiosConfig: any = {
    url: '/infra/announce/stream',
    method: 'post',
    headers: {},
  };
  const handlers =
    (requestClient.instance.interceptors.request as any)?.handlers ?? [];
  for (const handler of handlers) {
    if (typeof handler?.fulfilled === 'function') {
      const next = await handler.fulfilled(axiosConfig);
      if (next) {
        Object.assign(axiosConfig, next);
      }
    }
  }

  const headers = new Headers();
  Object.entries((axiosConfig.headers ?? {}) as Record<string, string>).forEach(
    ([key, value]) => headers.set(key, String(value)),
  );
  headers.set('accept', 'text/event-stream');
  headers.set('content-type', 'application/json');
  return headers;
}

function notifyAnnounceStreamListeners() {
  announceStreamListeners.forEach((listener) => {
    try {
      listener();
    } catch {
      // 单个订阅者异常不影响其他订阅者
    }
  });
}

function scheduleAnnounceStreamReconnect() {
  if (announceReconnectTimer || announceStreamListeners.size === 0) {
    return;
  }
  const delay = Math.min(30_000, 1_000 * 2 ** announceRetryCount);
  announceRetryCount = Math.min(announceRetryCount + 1, 5);
  announceReconnectTimer = setTimeout(() => {
    announceReconnectTimer = undefined;
    void openAnnounceStream();
  }, delay);
}

/**
 * 使用 XMLHttpRequest 而非 requestClient.postSSE(fetch) 建立公告 SSE：
 * 当前 fetch + ReadableStream 在 Vite 代理下 reader.read() 不会返回分片，XHR 的 onprogress 可正常流式读取。
 */
async function openAnnounceStream() {
  if (announceStreamConnecting || announceStreamListeners.size === 0) {
    return;
  }
  announceStreamConnecting = true;

  try {
    const headers = await buildAnnounceSseHeaders();
    const baseUrl = (requestClient.getBaseUrl() ?? '').replace(/\/+$/, '');
    const url = `${baseUrl}/infra/announce/stream`;
    const xhr = new XMLHttpRequest();
    xhr.open('POST', url, true);
    headers.forEach((value, key) => xhr.setRequestHeader(key, value));

    let buffer = '';
    let processed = 0;
    let finished = false;
    const abort = () => xhr.abort();
    abortAnnounceStream = abort;

    const consume = () => {
      const text = xhr.responseText;
      const chunk = text.slice(processed);
      if (!chunk) {
        return;
      }
      processed = text.length;
      buffer += chunk;
      const { frames, rest } = splitSseFrames(buffer);
      buffer = rest;
      for (const frame of frames) {
        const eventName = frame
          .split('\n')
          .map((line) => line.trim())
          .find((line) => line.startsWith('event:'))
          ?.slice(6)
          .trim();
        // ready 用于补偿连接建立前错过的变化；announce-changed 为服务端变更信号
        if (eventName === 'ready' || eventName === 'announce-changed') {
          announceRetryCount = 0;
          notifyAnnounceStreamListeners();
        }
      }
    };

    const finish = () => {
      if (finished) {
        return;
      }
      finished = true;
      consume();
      if (abortAnnounceStream === abort) {
        abortAnnounceStream = undefined;
      }
      announceStreamConnecting = false;
      scheduleAnnounceStreamReconnect();
    };

    xhr.onprogress = consume;
    xhr.onload = finish;
    xhr.onerror = finish;
    xhr.onabort = finish;
    xhr.ontimeout = finish;
    xhr.send('{}');
  } catch {
    announceStreamConnecting = false;
    scheduleAnnounceStreamReconnect();
  }
}

/**
 * 订阅公告变更（SSE）。多个订阅者共用一条连接，最后一个取消订阅时自动断开；
 * 服务端只推送变更信号，收到后请按自身权限重新调用 getAnnounceListApi。
 */
export function subscribeAnnounceUpdates(listener: AnnounceStreamListener) {
  announceStreamListeners.add(listener);
  void openAnnounceStream();

  return () => {
    announceStreamListeners.delete(listener);
    if (announceStreamListeners.size > 0) {
      return;
    }
    if (announceReconnectTimer) {
      clearTimeout(announceReconnectTimer);
      announceReconnectTimer = undefined;
    }
    announceRetryCount = 0;
    abortAnnounceStream?.();
    abortAnnounceStream = undefined;
  };
}

/** 公告详情（POST /announce/detail） */
export async function getAnnounceDetailApi(id: number) {
  return requestClient.post<AnnounceDTO>('/infra/announce/detail', { id });
}

/** 公告新增/修改（POST /announce/upsert，幂等：带 id 更新，不带新增） */
export async function upsertAnnounceApi(params: AnnounceUpsertParams) {
  return requestClient.post<AnnounceDTO>('/infra/announce/upsert', params);
}

/** 记录公告查看（POST /announce/view，仅更新浏览记录，无响应体） */
export async function viewAnnounceApi(announceId: number) {
  return requestClient.post<void>('/infra/announce/view', { announceId });
}
