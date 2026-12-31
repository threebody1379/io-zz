// SNS 内部 IM（io.zz.sns.im）模块接口
// 对接 sns-server /im/**，网关前缀 /sns，本地代理 /api/sns。
// 约定：业务接口全部 POST + JSON body；WebSocket 只做推送与心跳，发送一律走 HTTP。
import type { EnableStatus, PageResult } from '../common';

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

/** 转发消息在 content 中携带的原发送者标记（服务端写入，客户端只读展示） */
export interface ImForwardMark {
  forwardFrom?: string;
}

/** 引用快照（对应后端 QuoteContent） */
export interface ImQuoteContent {
  messageId?: number;
  senderName?: string;
  messageType?: ImMessageType;
  summary?: string;
}

/** 附件类消息公共内容（对应后端 FileContent） */
export interface ImFileContent extends ImForwardMark {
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
export interface ImTextContent extends ImForwardMark {
  text?: string;
}

/** 链接卡片内容（对应后端 LinkContent） */
export interface ImLinkContent extends ImForwardMark {
  url?: string;
  title?: string;
  description?: string;
}

/** 位置内容（对应后端 LocationContent） */
export interface ImLocationContent extends ImForwardMark {
  lat?: number;
  lng?: number;
  address?: string;
}

/** 系统提示内容（对应后端 SystemContent，仅服务端生成） */
export interface ImSystemContent extends ImForwardMark {
  tip?: string;
}

/** 撤回提示内容（对应后端 RecallContent，仅服务端生成） */
export interface ImRecallContent extends ImForwardMark {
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
  /** 引用快照（原文删除后仍可展示） */
  quote?: ImQuoteContent;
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
  /** 以下为当前账号的会话设置，双方互不影响；群聊仅 muted / pinned 有效 */
  muted?: boolean;
  pinned?: boolean;
  blocked?: boolean;
  remark?: string;
  /** 群聊：群主 accountId */
  groupOwnerId?: number;
  /** 群聊：是否全员禁言（开启后仅群主可发言） */
  groupMuted?: boolean;
  /** 群聊：当前账号禁言到期时间，过期视为未禁言 */
  memberMuteUntil?: string;
}

/** 会话设置（免打扰 / 置顶 / 黑名单 / 备注）；群聊仅支持前两项 */
export interface ImConversationSettings {
  conversationId?: number;
  muted?: boolean;
  pinned?: boolean;
  blocked?: boolean;
  remark?: string;
}

export interface ImAccountOption {
  id?: number;
  accountName?: string;
  nickName?: string;
}

/** 聊天中查看的对方账号资料（不含手机/邮箱等敏感字段） */
export interface ImAccountProfile {
  id?: number;
  accountName?: string;
  nickName?: string;
  avatar?: string;
  /** 账号启用状态，非在线状态 */
  status?: EnableStatus;
  orgId?: number;
  /** 是否有在线 WebSocket 会话 */
  online?: boolean;
}

export interface ImGroupDTO {
  id?: number;
  name?: string;
  notice?: string;
  ownerId?: number;
  status?: ImGroupStatus;
  /** 全员禁言：开启后仅群主可发言 */
  muted?: boolean;
  version?: number;
}

export interface ImGroupMemberDTO {
  id?: number;
  groupId?: number;
  accountId?: number;
  joinTime?: string;
  status?: string;
  /** 禁言到期时间，过期视为未禁言 */
  muteUntil?: string;
}

/** 成员禁言档位，与后端 ImGroupService.MuteDuration 一一对应 */
export type ImGroupMuteDuration = 'DAY' | 'HOUR' | 'MINUTES10' | 'NONE' | 'PERMANENT';

/** 收藏记录（保存消息快照，原消息删除后仍可查看） */
export interface ImFavoriteDTO {
  id?: number;
  accountId?: number;
  messageId?: number;
  conversationId?: number;
  senderId?: number;
  senderName?: string;
  messageType?: ImMessageType;
  content?: ImMessageContent;
  sendTime?: string;
  status?: 'DISABLE' | 'ENABLE';
  createTime?: string;
}

/** 置顶记录，字段与收藏快照一致（按账号隔离） */
export type ImMessagePinDTO = ImFavoriteDTO;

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

/** 聊天审计：当前租户全部会话（不按当前账号过滤已退群会话） */
export async function getImAuditConversationListApi(params: { limitSize?: number } = {}) {
  return requestClient.post<ImConversationDTO[]>('/sns/im/audit/conversation/list', params);
}

/** 聊天审计：按会话分页读取原始消息，不套用账号删除水位与撤回过滤 */
export async function getImAuditMessagePageApi(params: {
  conversationId: number;
  page?: number;
  pageSize?: number;
  sort?: string[];
}) {
  return requestClient.post<PageResult<ImMessageDTO>>('/sns/im/audit/message/page', params);
}

export async function getImConversationDetailApi(id: number) {
  return requestClient.post<ImConversationDTO>('/sns/im/conversation/detail', { id });
}

/** 发起单聊可选账号（当前租户），用于下拉框；keyword 由前端本地过滤 */
export async function getImAccountOptionsApi(keyword = '') {
  return requestClient.post<ImAccountOption[]>('/sns/im/conversation/account-options', { keyword });
}

/** 聊天头像点击：查看同租户对方账号资料与在线状态 */
export async function getImAccountProfileApi(accountId: number) {
  return requestClient.post<ImAccountProfile>('/sns/im/conversation/profile', { accountId });
}

/** 当前租户在线账号 ID 集合 */
export async function getImOnlineAccountIdsApi() {
  return requestClient.post<number[]>('/sns/im/conversation/online-ids', {});
}

/** 单聊会话设置：查询 */
export async function getImConversationSettingsApi(conversationId: number) {
  return requestClient.post<ImConversationSettings>('/sns/im/conversation/settings', { conversationId });
}

/** 单聊会话设置：局部更新，remark 传空串表示清除备注 */
export async function upsertImConversationSettingsApi(params: ImConversationSettings & { conversationId: number }) {
  return requestClient.post<ImConversationSettings>('/sns/im/conversation/settings/upsert', params);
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
  /** 被引用消息 ID，服务端生成 quote 快照 */
  quoteMessageId?: number;
  receiverId?: number;
}) {
  return requestClient.post<ImMessageDTO>('/sns/im/message/upsert', params);
}

/** 转发消息：单条或多条，服务端逐条重发到目标会话 */
export async function forwardImMessagesApi(params: {
  messageIds: number[];
  targetConversationId: number;
}) {
  return requestClient.post<ImMessageDTO[]>('/sns/im/message/forward', params);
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

/** 查找聊天消息（已套用删除水位与撤回过滤） */
export async function searchImMessagesApi(params: {
  conversationId: number;
  keyword: string;
  limitSize?: number;
}) {
  return requestClient.post<ImMessageDTO[]>('/sns/im/message/search', params);
}

/** 清空当前账号的聊天记录（只对自己隐藏） */
export async function clearImMessagesApi(conversationId: number) {
  return requestClient.post<void>('/sns/im/message/clear', { conversationId });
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

/** 群主开关全员禁言 */
export async function setImGroupMutedApi(params: { groupId: number; muted: boolean }) {
  return requestClient.post<void>('/sns/im/group/mute', params);
}

/** 群主移除成员（软删为 QUIT） */
export async function removeImGroupMembersApi(params: { accountIds: number[]; groupId: number }) {
  return requestClient.post<void>('/sns/im/group/members/remove', params);
}

/** 群主按档位禁言 / 解除禁言成员 */
export async function muteImGroupMemberApi(params: {
  accountId: number;
  duration: ImGroupMuteDuration;
  groupId: number;
}) {
  return requestClient.post<void>('/sns/im/group/members/mute', params);
}

/** 当前账号退出群聊；群主不可退出 */
export async function quitImGroupApi(groupId: number) {
  return requestClient.post<void>('/sns/im/group/quit', { groupId });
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

/** 我的收藏列表（按当前账号隔离，最多 200 条） */
export async function getImFavoriteListApi(limitSize = 200) {
  return requestClient.post<ImFavoriteDTO[]>('/sns/im/favorite/list', { limitSize });
}

/** 收藏 / 取消收藏，返回切换后是否收藏 */
export async function toggleImFavoriteApi(messageId: number) {
  return requestClient.post<boolean>('/sns/im/favorite/toggle', { messageId });
}

/** 当前账号在会话内的置顶消息，按置顶时间倒序 */
export async function getImMessagePinListApi(conversationId: number, limitSize = 50) {
  return requestClient.post<ImMessagePinDTO[]>('/sns/im/message/pin/list', {
    conversationId,
    limitSize,
  });
}

/** 置顶 / 取消置顶，返回切换后是否置顶 */
export async function toggleImMessagePinApi(messageId: number) {
  return requestClient.post<boolean>('/sns/im/message/pin/toggle', { messageId });
}

/**
 * 文件类消息下载：服务端按消息鉴权后回传字节流，按 Content-Disposition 的文件名保存。
 */
export async function downloadImFileApi(messageId: number) {
  const resp = (await requestClient.download<Blob>('/sns/im/file/download', {
    params: { messageId },
    responseReturn: 'raw',
  })) as unknown as { data: Blob; headers: Record<string, string> };
  const cd = resp.headers?.['content-disposition'] ?? '';
  const match = cd.match(/filename\*=UTF-8''([^;]+)/i) ?? cd.match(/filename="?([^";]+)"?/i);
  const rawName = match?.[1];
  const fileName = rawName ? decodeURIComponent(rawName) : `im-file-${messageId}`;
  const url = URL.createObjectURL(resp.data);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}
