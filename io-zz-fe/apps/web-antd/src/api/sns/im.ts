// SNS 内部 IM（io.zz.sns.im）模块接口
// 对接 sns-server /im/**，网关前缀 /sns，本地代理 /api/sns。
// 约定：业务接口全部 POST + JSON body；WebSocket 只做推送与心跳，发送一律走 HTTP。
import type { PageResult } from '../common';

import { requestClient } from '#/api/request';

/** 消息类型（对应后端 Message.MsgType；SYSTEM / RECALL 只由服务端生成） */
export type ImMessageType =
  | 'AUDIO'
  | 'FILE'
  | 'IMAGE'
  | 'LINK'
  | 'LOCATION'
  | 'RECALL'
  | 'SYSTEM'
  | 'TEXT'
  | 'VIDEO';

/** 客户端可直接发送的消息类型 */
export type ImSendMessageType = Exclude<ImMessageType, 'RECALL' | 'SYSTEM'>;

/** 会话类型 */
export type ImConversationType = 'GROUP' | 'PRIVATE';

/** 群状态 */
export type ImGroupStatus = 'DISABLE' | 'ENABLE';

/** 附件类消息公共内容（对应后端 FileContent） */
export interface ImFileContent {
  fileKey?: string;
  url?: string;
  previewUrl?: string;
  fileName?: string;
  fileSize?: number;
  md5?: string;
}

/** 图片内容（对应后端 ImageContent） */
export interface ImImageContent extends ImFileContent {
  width?: number;
  height?: number;
}

/** 语音内容（对应后端 AudioContent，duration 为秒） */
export interface ImAudioContent extends ImFileContent {
  duration?: number;
}

/** 视频内容（对应后端 VideoContent） */
export interface ImVideoContent extends ImFileContent {
  duration?: number;
  width?: number;
  height?: number;
}

/** 文本内容（对应后端 TextContent） */
export interface ImTextContent {
  text?: string;
}

/** 链接卡片内容（对应后端 LinkContent） */
export interface ImLinkContent {
  url?: string;
  title?: string;
  description?: string;
}

/** 位置内容（对应后端 LocationContent） */
export interface ImLocationContent {
  lat?: number;
  lng?: number;
  address?: string;
}

/** 系统提示内容（对应后端 SystemContent，仅服务端生成） */
export interface ImSystemContent {
  tip?: string;
}

/** 撤回提示内容（对应后端 RecallContent，仅服务端生成） */
export interface ImRecallContent {
  recallOf?: number | string;
  tip?: string;
}

/** messageType → content 实体，与后端 MsgType#getContentClass() 一一对应 */
export interface ImMessageContentMap {
  TEXT: ImTextContent;
  IMAGE: ImImageContent;
  FILE: ImFileContent;
  AUDIO: ImAudioContent;
  VIDEO: ImVideoContent;
  LINK: ImLinkContent;
  LOCATION: ImLocationContent;
  SYSTEM: ImSystemContent;
  RECALL: ImRecallContent;
}

export type ImMessageContent = ImMessageContentMap[ImMessageType];
export type ImSendMessageContent = ImMessageContentMap[ImSendMessageType];

export interface ImMessageDTO {
  id?: number;
  conversationId?: number;
  senderId?: number;
  senderName?: string;
  receiverId?: number;
  messageType?: ImMessageType;
  content?: ImMessageContent;
  clientMsgId?: string;
  sendTime?: string;
  /** 自己发出的消息：已读人数（单聊 0/1） */
  readCount?: number;
  /** 自己发出的消息：未读人数 */
  unreadCount?: number;
}

/** 按消息类型取展示文本；与后端各内容实体的字段口径一致 */
export function imContentText(message: ImMessageDTO): string {
  const content = message.content;
  switch (message.messageType) {
    case 'AUDIO':
    case 'FILE':
    case 'IMAGE':
    case 'VIDEO':
      return (content as ImFileContent | undefined)?.fileName || '';
    case 'LINK': {
      const link = content as ImLinkContent | undefined;
      return link?.title || link?.url || '';
    }
    case 'LOCATION':
      return (content as ImLocationContent | undefined)?.address || '';
    case 'RECALL':
      return (content as ImRecallContent | undefined)?.tip || '';
    case 'SYSTEM':
      return (content as ImSystemContent | undefined)?.tip || '';
    case 'TEXT':
      return (content as ImTextContent | undefined)?.text || '';
    default:
      return '';
  }
}

/** 撤回消息对应的原消息 id */
export function imRecallOf(message: ImMessageDTO): number | string | undefined {
  if (message.messageType !== 'RECALL') {
    return undefined;
  }
  return (message.content as ImRecallContent | undefined)?.recallOf;
}

export interface ImConversationDTO {
  id?: number;
  type?: ImConversationType;
  accountA?: number;
  accountB?: number;
  groupId?: number;
  lastMessageId?: number;
  lastMessageTime?: string;
  /** 当前账号未读数 */
  unreadCount?: number;
}

export interface ImAccountOption {
  id?: number;
  accountName?: string;
  nickName?: string;
}

export interface ImGroupDTO {
  id?: number;
  name?: string;
  notice?: string;
  ownerId?: number;
  status?: ImGroupStatus;
  version?: number;
}

export interface ImGroupMemberDTO {
  id?: number;
  groupId?: number;
  accountId?: number;
  joinTime?: string;
  status?: string;
}

export interface ImFileUploadResult {
  fileKey?: string;
  url?: string;
  previewUrl?: string;
  md5?: string;
  fileName?: string;
  fileSize?: number;
}

/** 换一次性 WS ticket（TTL 60s，一次性消费）；必须按对象取字段，避免裸 String 被统一响应包装 */
export async function getImWsTicketApi() {
  return requestClient.post<{ ticket: string }>('/sns/im/ws-ticket', {});
}

export async function getImConversationListApi(params: { limitSize?: number } = {}) {
  return requestClient.post<ImConversationDTO[]>('/sns/im/conversation/list', params);
}

export async function getImConversationDetailApi(id: number) {
  return requestClient.post<ImConversationDTO>('/sns/im/conversation/detail', { id });
}

/** 发起单聊可选账号（当前租户），用于下拉框；keyword 由前端本地过滤 */
export async function getImAccountOptionsApi(keyword = '') {
  return requestClient.post<ImAccountOption[]>('/sns/im/conversation/account-options', { keyword });
}

/** 发起单聊：传对方 IAM accountId，服务端校验同租户并归一化会话 */
export async function startImPrivateConversationApi(peerAccountId: number) {
  return requestClient.post<ImConversationDTO>('/sns/im/conversation/private', { peerAccountId });
}

export async function markImConversationReadApi(params: {
  conversationId: number;
  messageId: number;
}) {
  return requestClient.post<void>('/sns/im/conversation/read', params);
}

/** 撤销已读 / 标记未读：单聊与群聊同语义 */
export async function markImConversationUnreadApi(conversationId: number) {
  return requestClient.post<void>('/sns/im/conversation/unread', { conversationId });
}

export async function getImMessagePageApi(params: {
  conversationId: number;
  page?: number;
  pageSize?: number;
  sort?: string[];
}) {
  return requestClient.post<PageResult<ImMessageDTO>>('/sns/im/message/page', params);
}

export async function getImMessageListApi(params: {
  conversationId: number;
  limitSize?: number;
}) {
  return requestClient.post<ImMessageDTO[]>('/sns/im/message/list', params);
}

/** 上线后按游标增量拉取 */
export async function syncImMessageApi(params: { conversationId: number; cursor?: number }) {
  return requestClient.post<ImMessageDTO[]>('/sns/im/message/sync', params);
}

export async function sendImMessageApi(params: {
  clientMsgId?: string;
  /** 结构由 messageType 决定，按 ImMessageContentMap 传对应实体 */
  content: ImSendMessageContent;
  conversationId: number;
  messageType: ImSendMessageType;
  receiverId?: number;
}) {
  return requestClient.post<ImMessageDTO>('/sns/im/message/upsert', params);
}

export async function recallImMessageApi(messageId: number) {
  return requestClient.post<ImMessageDTO>('/sns/im/message/recall', { messageId });
}

export async function deleteImMessageApi(params: {
  conversationId: number;
  deleteType: 'CHAT' | 'MESSAGE';
  messageId?: number;
}) {
  return requestClient.post<void>('/sns/im/message/delete', params);
}

export async function getImGroupListApi(params: { limitSize?: number } = {}) {
  return requestClient.post<ImGroupDTO[]>('/sns/im/group/list', params);
}

export async function upsertImGroupApi(params: {
  id?: number;
  name: string;
  notice?: string;
  status?: ImGroupStatus;
}) {
  return requestClient.post<ImGroupDTO>('/sns/im/group/upsert', params);
}

export async function getImGroupMembersApi(groupId: number) {
  return requestClient.post<ImGroupMemberDTO[]>('/sns/im/group/members', { id: groupId });
}

export async function addImGroupMembersApi(params: {
  accountIds: number[];
  groupId: number;
}) {
  return requestClient.post<void>('/sns/im/group/members/add', params);
}

/** bytes 为 base64（不含 data: 前缀），后端按 byte[] 解码 */
export async function uploadImFileApi(params: {
  bizNo?: string;
  bytes: string;
  contentType?: string;
  fileName: string;
}) {
  return requestClient.post<ImFileUploadResult>('/sns/im/file/upload', params);
}
