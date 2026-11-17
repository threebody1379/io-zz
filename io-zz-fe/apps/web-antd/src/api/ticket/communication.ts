import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';
import { cachedWebOptions } from '../common';

/**
 * 工单沟通记录模块接口
 * @description 对接 ticket-server /ticket/communication/**；
 * 记录工单处理过程中客服与客户的沟通往来（方式/方向/内容/对方联系人/沟通时间）。
 */

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ticket/communication/web-options';

/** 沟通方式 */
export type TicketCommunicationType =
  | 'EMAIL'
  | 'IN_PERSON'
  | 'OTHER'
  | 'PHONE'
  | 'SMS'
  | 'WECHAT';

/** 沟通方向：IN 客户发起 / OUT 客服发起 */
export type TicketCommunicationDirection = 'IN' | 'OUT';

/** 沟通方式内置兜底字典 */
const TYPE_OPTIONS: WebOption[] = [
  { code: 'PHONE', name: '电话' },
  { code: 'WECHAT', name: '微信' },
  { code: 'EMAIL', name: '邮件' },
  { code: 'SMS', name: '短信' },
  { code: 'IN_PERSON', name: '当面' },
  { code: 'OTHER', name: '其他' },
];

/** 沟通方向内置兜底字典 */
const DIRECTION_OPTIONS: WebOption[] = [
  { code: 'IN', name: '客户发起' },
  { code: 'OUT', name: '客服发起' },
];

/** 沟通记录实体 */
export interface TicketCommunicationDTO extends BaseDTO {
  /** 工单ID */
  ticketId: number;
  /** 沟通方式 */
  type?: TicketCommunicationType;
  /** 沟通方向 */
  direction?: TicketCommunicationDirection;
  /** 沟通内容 */
  content?: string;
  /** 沟通对象（对方联系人） */
  contact?: string;
  /** 沟通发生时间；空表示取创建时间 */
  communicateTime?: string;
}

export interface TicketCommunicationPageQuery extends PageParams {
  ticketId?: number;
  type?: TicketCommunicationType;
  direction?: TicketCommunicationDirection;
  limitSize?: number;
}

export interface TicketCommunicationUpsertParams extends BaseUpsertParams {
  ticketId?: number;
  type?: TicketCommunicationType;
  direction?: TicketCommunicationDirection;
  content?: string;
  contact?: string;
  communicateTime?: string;
}

async function communicationWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 沟通方式下拉选项（web-options 缓存，含内置兜底） */
export function getTicketCommunicationTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, communicationWebOptionsApi)
    .then((groups) => (groups.types?.length ? groups.types : TYPE_OPTIONS))
    .catch(() => TYPE_OPTIONS);
}

/** 沟通方向下拉选项（web-options 缓存，含内置兜底） */
export function getTicketCommunicationDirectionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, communicationWebOptionsApi)
    .then((groups) => (groups.directions?.length ? groups.directions : DIRECTION_OPTIONS))
    .catch(() => DIRECTION_OPTIONS);
}

/** 分页查询 */
export async function getTicketCommunicationPageApi(params: TicketCommunicationPageQuery) {
  return requestClient.post<PageResult<TicketCommunicationDTO>>(
    '/ticket/communication/page',
    params,
  );
}

/** 列表查询（工单详情沟通记录） */
export async function getTicketCommunicationListApi(params: TicketCommunicationPageQuery) {
  return requestClient.post<TicketCommunicationDTO[]>('/ticket/communication/list', params);
}

/** 详情 */
export async function getTicketCommunicationDetailApi(id: number) {
  return requestClient.post<TicketCommunicationDTO>('/ticket/communication/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertTicketCommunicationApi(params: TicketCommunicationUpsertParams) {
  return requestClient.post<{ communication: TicketCommunicationDTO }>(
    '/ticket/communication/upsert',
    params,
  );
}
