// SNS 私信（sns_external_conversation / sns_external_message）模块接口
// 对接 sns-server /conversation/** 与 /message/**（网关前缀 /sns，本地代理 /api/sns）
// 约定：POST + JSON body；消息 append-only，不提供手工新增 / 修改；操作人由后端登录上下文注入。
//
// 关键契约：
// - 微信没有主动拉取粉丝消息的开放接口，收信走公众号 XML 事件回调，客服消息接口回复；
// - 会话只保留最近消息快照与未读水位，未读由 lastReadMessageId 推导；
// - 消息表无 tenant_id，所有查询必须传 conversationId 由后端校验归属；
// - /message/sync 为未来支持主动拉取的平台预留，微信调用会返回明确的参数错误。
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
} from '../common';

import { requestClient } from '#/api/request';

import { getSnsAccountPlatformOptions } from './account';

/** 平台大类（对应后端 Account.Platform） */
export type SnsMessagePlatform = 'WECHAT' | 'XIAOHONGSHU';

/** 会话状态（对应后端 Conversation.ConversationStatus） */
export type SnsConversationStatus = 'OPEN' | 'CLOSED';

/** 消息方向（对应后端 Message.MessageDirection） */
export type SnsMessageDirection = 'IN' | 'OUT';

/** 消息类型（对应后端 Message.MessageType） */
export type SnsMessageType =
  | 'EVENT'
  | 'IMAGE'
  | 'LINK'
  | 'OTHER'
  | 'TEXT'
  | 'VIDEO'
  | 'VOICE';

/** 兜底字典（后端 /conversation、/message 暂无 web-options） */
export const SNS_CONVERSATION_STATUS_OPTIONS: WebOption[] = [
  { code: 'OPEN', name: '进行中' },
  { code: 'CLOSED', name: '已关闭' },
];

export const SNS_MESSAGE_DIRECTION_OPTIONS: WebOption[] = [
  { code: 'IN', name: '接收' },
  { code: 'OUT', name: '发送' },
];

export const SNS_MESSAGE_TYPE_OPTIONS: WebOption[] = [
  { code: 'TEXT', name: '文本' },
  { code: 'IMAGE', name: '图片' },
  { code: 'VOICE', name: '语音' },
  { code: 'VIDEO', name: '视频' },
  { code: 'LINK', name: '链接' },
  { code: 'EVENT', name: '事件' },
  { code: 'OTHER', name: '其它' },
];

/** 私信会话实体 */
export interface SnsConversationDTO extends BaseDTO {
  platform?: SnsMessagePlatform;
  /** 所属账号 sns_external_account.id */
  accountId?: number;
  /** 平台会话 ID（微信为对端 openid） */
  platformConversationId?: string;
  /** 对端粉丝平台 ID */
  platformFanId?: string;
  /** 最近一条消息摘要（快照） */
  lastMessage?: string;
  lastMessageTime?: string;
  /** 最近已读消息的平台 ID */
  lastReadMessageId?: string;
  unreadCount?: number;
  status?: SnsConversationStatus;
}

/** 消息明细实体（append-only） */
export interface SnsMessageDTO extends BaseDTO {
  platform?: SnsMessagePlatform;
  accountId?: number;
  conversationId?: number;
  platformMessageId?: string;
  direction?: SnsMessageDirection;
  messageType?: SnsMessageType;
  platformFanId?: string;
  content?: string;
  sendTime?: string;
}

/** 会话分页查询参数 */
export interface SnsConversationPageQuery extends PageParams {
  id?: number;
  accountId?: number;
  platform?: SnsMessagePlatform;
  platformFanId?: string;
  status?: SnsConversationStatus;
  /** 只看未读会话 */
  unreadOnly?: boolean;
  /** 排序，形如 lastMessageTime__DESC；缺省后端按该字段倒序 */
  sort?: string[];
}

/** 消息分页查询参数（conversationId 必填） */
export interface SnsMessagePageQuery extends PageParams {
  conversationId: number;
  direction?: SnsMessageDirection;
  messageType?: SnsMessageType;
  /** 排序，形如 sendTime__ASC；缺省后端按该字段正序 */
  sort?: string[];
}

/** 标记已读请求 */
export interface SnsConversationReadParams {
  id: number;
  /** 不传则由后端取会话内最近一条接收消息 */
  lastReadMessageId?: string;
}

/** 回复私信请求：传 conversationId 时账号 / 粉丝 ID 可省略 */
export interface SnsMessageReplyParams {
  conversationId?: number;
  accountId?: number;
  platformFanId?: string;
  content: string;
}

/** 回复结果 */
export interface SnsMessageReplyResult {
  conversationId?: number;
  messageId?: number;
  platformMessageId?: string;
}

/** 主动拉取请求（未来平台） */
export interface SnsMessageSyncParams {
  accountId: number;
  cursor?: string;
  size?: number;
}

/** 主动拉取结果 */
export interface SnsMessageSyncResult {
  accountId?: number;
  platform?: SnsMessagePlatform;
  fetched?: number;
  inserted?: number;
  nextCursor?: string;
  hasMore?: boolean;
}

/** 平台下拉（复用账号域，避免两处枚举漂移） */
export function getSnsMessagePlatformOptions() {
  return getSnsAccountPlatformOptions();
}

/** 分页查询会话 */
export async function getSnsConversationPageApi(params: SnsConversationPageQuery) {
  return requestClient.post<PageResult<SnsConversationDTO>>('/sns/conversation/page', params);
}

/** 会话详情 */
export async function getSnsConversationDetailApi(id: number) {
  return requestClient.post<SnsConversationDTO>('/sns/conversation/detail', { id });
}

/** 标记会话已读 */
export async function readSnsConversationApi(params: SnsConversationReadParams) {
  return requestClient.post<SnsConversationDTO>('/sns/conversation/read', params);
}

/** 分页查询消息 */
export async function getSnsMessagePageApi(params: SnsMessagePageQuery) {
  return requestClient.post<PageResult<SnsMessageDTO>>('/sns/message/page', params);
}

/** 回复私信 */
export async function replySnsMessageApi(params: SnsMessageReplyParams) {
  return requestClient.post<SnsMessageReplyResult>('/sns/message/reply', params);
}

/** 从平台主动拉取一页私信（微信不支持，走事件回调） */
export async function syncSnsMessagesApi(params: SnsMessageSyncParams) {
  return requestClient.post<SnsMessageSyncResult>('/sns/message/sync', params);
}
