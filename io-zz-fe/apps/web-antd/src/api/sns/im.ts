// SNS 内部 IM（io.zz.sns.im）模块接口
// 对接 sns-server /im/**，网关前缀 /sns，本地代理 /api/sns。
// 约定：业务接口全部 POST + JSON body；WebSocket 只做推送与心跳，发送一律走 HTTP。
import type { PageResult } from '../common';

import { requestClient } from '#/api/request';

/** 消息类型（对应后端 Message.MsgType） */
export type ImMessageType = 'FILE' | 'IMAGE' | 'RECALL' | 'SYSTEM' | 'TEXT';

/** 会话类型 */
export type ImConversationType = 'GROUP' | 'PRIVATE';

/** 群状态 */
export type ImGroupStatus = 'DISABLE' | 'ENABLE';

export interface ImMessageDTO {
  id?: number;
  conversationId?: number;
  senderId?: number;
  senderName?: string;
  receiverId?: number;
  messageType?: ImMessageType;
  content?: string;
  clientMsgId?: string;
  sendTime?: string;
  ext?: Record<string, any>;
}

export interface ImConversationDTO {
  id?: number;
  type?: ImConversationType;
  accountA?: number;
  accountB?: number;
  groupId?: number;
  lastMessageId?: number;
  lastMessageTime?: string;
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
  conversationId: number;
  receiverId?: number;
  messageType: ImMessageType;
  content?: string;
  ext?: Record<string, any>;
  clientMsgId?: string;
}) {
  return requestClient.post<ImMessageDTO>('/sns/im/message/upsert', params);
}

export async function recallImMessageApi(messageId: number) {
  return requestClient.post<ImMessageDTO>('/sns/im/message/recall', { messageId });
}

export async function deleteImMessageApi(params: {
  conversationId: number;
  messageId?: number;
  deleteType: 'CHAT' | 'MESSAGE';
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
  groupId: number;
  accountIds: number[];
}) {
  return requestClient.post<void>('/sns/im/group/members/add', params);
}

/** bytes 为 base64（不含 data: 前缀），后端按 byte[] 解码 */
export async function uploadImFileApi(params: {
  fileName: string;
  contentType?: string;
  bytes: string;
  bizNo?: string;
}) {
  return requestClient.post<ImFileUploadResult>('/sns/im/file/upload', params);
}
