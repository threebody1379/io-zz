import type {
  ImAudioContent,
  ImConversationDTO,
  ImFileContent,
  ImImageContent,
  ImLocationContent,
  ImMessageDTO,
  ImSendMessageContent,
  ImSendMessageType,
  ImVideoContent,
} from '#/api';

import { computed, ref } from 'vue';

import { useUserStore } from '@vben/stores';

import { defineStore } from 'pinia';

import {
  getImConversationListApi,
  getImMessageListApi,
  getImOnlineAccountIdsApi,
  getImWsTicketApi,
  imRecallOf,
  markImConversationReadApi,
  sendImMessageApi,
  startImPrivateConversationApi,
  syncImMessageApi,
  uploadImFileApi,
} from '#/api';

/** 生产用 wss + 网关地址；本地未配置时走 Vite 的 /api/sns 代理（代理已开启 ws） */
const WS_URL =
  (import.meta.env.VITE_SNS_IM_WS_URL ?? '').trim() ||
  `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/api/sns/im/ws`;

type AttachmentType = Extract<ImSendMessageType, 'AUDIO' | 'FILE' | 'IMAGE' | 'VIDEO'>;

function uuid() {
  return globalThis.crypto?.randomUUID?.() ?? `${Date.now()}-${Math.random()}`;
}

function readFileAsBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).split(',')[1] ?? '');
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(file);
  });
}

function readImageSize(file: File): Promise<{ height?: number; width?: number; }> {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file);
    const image = new Image();
    image.onload = () => {
      const size = { width: image.naturalWidth, height: image.naturalHeight };
      URL.revokeObjectURL(url);
      resolve(size);
    };
    image.onerror = () => {
      URL.revokeObjectURL(url);
      resolve({});
    };
    image.src = url;
  });
}

function readMediaMetadata(
  file: File,
  tag: 'audio' | 'video',
): Promise<{ duration?: number; height?: number; width?: number; }> {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file);
    const media = document.createElement(tag);
    const done = (meta: { duration?: number; height?: number; width?: number; }) => {
      URL.revokeObjectURL(url);
      resolve(meta);
    };
    media.preload = 'metadata';
    media.onloadedmetadata = () => {
      const duration = Number.isFinite(media.duration) ? Math.round(media.duration) : undefined;
      if (tag === 'video') {
        const video = media as HTMLVideoElement;
        done({ duration, width: video.videoWidth, height: video.videoHeight });
      } else {
        done({ duration });
      }
    };
    media.onerror = () => done({});
    media.src = url;
  });
}

export const useImStore = defineStore('im', () => {
  const connected = ref(false);
  const sending = ref(false);
  const onlineAccountIds = ref<Set<number>>(new Set());
  const conversations = ref<ImConversationDTO[]>([]);
  const messages = ref<Record<number, ImMessageDTO[]>>({});
  const activeConversationId = ref<null | number>(null);

  let socket: null | WebSocket = null;
  let heartbeatTimer: number | undefined;
  let reconnectTimer: number | undefined;
  let listReloadTimer: number | undefined;
  let manuallyClosed = false;

  const currentAccountId = computed(() => Number(useUserStore().userInfo?.userId || 0));
  const activeMessages = computed(() =>
    activeConversationId.value === null ? [] : messages.value[activeConversationId.value] ?? [],
  );

  function startHeartbeat() {
    if (heartbeatTimer !== undefined) {
      window.clearInterval(heartbeatTimer);
    }
    heartbeatTimer = window.setInterval(() => {
      if (socket?.readyState === WebSocket.OPEN) {
        socket.send(JSON.stringify({ cmd: 1, data: {} }));
      }
    }, 25_000);
  }

  function applyPresence(data: { accountId?: number; online?: boolean }) {
    const accountId = Number(data.accountId ?? 0);
    const online = data.online === true;
    if (!accountId) {
      return;
    }
    const next = new Set(onlineAccountIds.value);
    if (online) {
      next.add(accountId);
    } else {
      next.delete(accountId);
    }
    onlineAccountIds.value = next;
  }

  function isOnline(accountId?: number) {
    return accountId ? onlineAccountIds.value.has(Number(accountId)) : false;
  }

  async function loadOnlineAccounts() {
    try {
      onlineAccountIds.value = new Set(await getImOnlineAccountIdsApi());
    } catch {
      // 刷新失败时保留已有状态，等待后续上下线推送
    }
  }

  /** 收到未知会话的推送时补拉会话列表（例如刚被拉入群） */
  function scheduleConversationReload() {
    if (listReloadTimer !== undefined) {
      return;
    }
    listReloadTimer = window.setTimeout(() => {
      listReloadTimer = undefined;
      void loadConversations().catch(() => {
        // 刷新失败保留现状，后续推送会再次触发
      });
    }, 200);
  }

  function applyPush(message: ImMessageDTO) {
    if (!message.id || !message.conversationId) {
      return;
    }
    const conversationId = message.conversationId;
    const list = [...(messages.value[conversationId] ?? [])];
    const recalledIdRaw = imRecallOf(message);
    if (message.messageType === 'RECALL' && recalledIdRaw != null) {
      const recalledId = Number(recalledIdRaw);
      const index = list.findIndex((item) => item.id === recalledId);
      if (index >= 0) {
        list.splice(index, 1);
      }
    }
    if (list.some((item) => item.id === message.id)) {
      return;
    }
    messages.value[conversationId] = [...list, message].sort((a, b) => (a.id ?? 0) - (b.id ?? 0));
    const conversation = conversations.value.find((item) => item.id === conversationId);
    if (conversation) {
      conversation.lastMessageId = message.id;
      conversation.lastMessageTime = message.sendTime;
    } else {
      // 刚入群时会话列表还没拉到该会话，补拉一次
      scheduleConversationReload();
    }
    if (
      activeConversationId.value === conversationId &&
      message.senderId !== currentAccountId.value
    ) {
      void markImConversationReadApi({
        conversationId,
        messageId: message.id,
      }).then(() => {
        if (conversation) {
          conversation.unreadCount = 0;
        }
      });
    }
  }

  function scheduleReconnect() {
    if (manuallyClosed || reconnectTimer !== undefined) {
      return;
    }
    reconnectTimer = window.setTimeout(() => {
      reconnectTimer = undefined;
      void connect();
    }, 3000);
  }

  async function connect() {
    if (socket && socket.readyState <= WebSocket.OPEN) {
      return;
    }
    manuallyClosed = false;
    try {
      const { ticket } = await getImWsTicketApi();
      const url = `${WS_URL}${WS_URL.includes('?') ? '&' : '?'}ticket=${encodeURIComponent(ticket)}`;
      socket = new WebSocket(url);
      socket.onopen = () => {
        connected.value = true;
        startHeartbeat();
        void loadConversations();
        void loadOnlineAccounts();
        void syncActive();
      };
      socket.onmessage = (event) => {
        try {
          const frame = JSON.parse(String(event.data)) as {
            cmd?: number;
            data?: ImMessageDTO | { accountId?: number; online?: boolean };
          };
          if (frame.cmd === 11 && frame.data) {
            applyPresence(frame.data as { accountId?: number; online?: boolean });
          } else if ([3, 4, 5, 10].includes(frame.cmd ?? 0) && frame.data) {
            applyPush(frame.data as ImMessageDTO);
          }
        } catch {
          // 忽略非法帧
        }
      };
      socket.onclose = () => {
        connected.value = false;
        if (heartbeatTimer !== undefined) {
          window.clearInterval(heartbeatTimer);
          heartbeatTimer = undefined;
        }
        scheduleReconnect();
      };
    } catch {
      connected.value = false;
      scheduleReconnect();
    }
  }

  function disconnect() {
    manuallyClosed = true;
    if (reconnectTimer !== undefined) {
      window.clearTimeout(reconnectTimer);
      reconnectTimer = undefined;
    }
    if (heartbeatTimer !== undefined) {
      window.clearInterval(heartbeatTimer);
      heartbeatTimer = undefined;
    }
    if (listReloadTimer !== undefined) {
      window.clearTimeout(listReloadTimer);
      listReloadTimer = undefined;
    }
    socket?.close();
    socket = null;
    connected.value = false;
  }

  async function loadConversations() {
    conversations.value = await getImConversationListApi({ limitSize: 200 });
  }

  function updateConversationSettings(conversationId: number, settings: Partial<ImConversationDTO>) {
    const conversation = conversations.value.find((item) => item.id === conversationId);
    if (conversation) {
      Object.assign(conversation, settings);
    }
  }

  function clearConversationMessages(conversationId: number) {
    messages.value[conversationId] = [];
    const conversation = conversations.value.find((item) => item.id === conversationId);
    if (conversation) {
      conversation.lastMessageId = 0;
      conversation.lastMessageTime = undefined;
      conversation.unreadCount = 0;
    }
  }

  /** 退群 / 被移除后立即从会话列表与消息缓存中摘除 */
  function removeConversation(conversationId: number) {
    conversations.value = conversations.value.filter((item) => item.id !== conversationId);
    delete messages.value[conversationId];
    if (activeConversationId.value === conversationId) {
      activeConversationId.value = null;
    }
  }

  async function startPrivateConversation(peerAccountId: number) {
    const conversation = await startImPrivateConversationApi(peerAccountId);
    if (!conversations.value.some((item) => item.id === conversation.id)) {
      conversations.value = [conversation, ...conversations.value];
    }
    await selectConversation(conversation.id!);
    return conversation;
  }

  async function selectConversation(id: number) {
    activeConversationId.value = id;
    messages.value[id] = await getImMessageListApi({ conversationId: id, limitSize: 200 });
    const last = messages.value[id].at(-1);
    if (last?.id) {
      await markImConversationReadApi({ conversationId: id, messageId: last.id });
      const conversation = conversations.value.find((item) => item.id === id);
      if (conversation) {
        conversation.unreadCount = 0;
      }
    }
  }

  async function syncActive() {
    const id = activeConversationId.value;
    if (!id) {
      return;
    }
    const list = messages.value[id] ?? [];
    const cursor = list.at(-1)?.id ?? 0;
    const rows = await syncImMessageApi({ conversationId: id, cursor });
    rows.forEach(applyPush);
  }

  async function sendContent(
    messageType: ImSendMessageType,
    content: ImSendMessageContent,
    quoteMessageId?: number,
  ) {
    const id = activeConversationId.value;
    if (!id) {
      return;
    }
    await sendImMessageApi({
      conversationId: id,
      messageType,
      content,
      quoteMessageId,
      clientMsgId: uuid(),
    });
  }

  async function sendMessage(text: string, quoteMessageId?: number) {
    if (!text.trim()) {
      return;
    }
    await sendContent('TEXT', { text }, quoteMessageId);
  }

  async function sendAttachment(file: File, type: AttachmentType, quoteMessageId?: number) {
    const id = activeConversationId.value;
    if (!id) {
      return;
    }
    sending.value = true;
    try {
      const bytes = await readFileAsBase64(file);
      const uploaded = await uploadImFileApi({
        fileName: file.name,
        contentType: file.type,
        bytes,
        bizNo: String(id),
      });
      const content: ImAudioContent & ImFileContent & ImImageContent & ImVideoContent = {
        fileKey: uploaded.fileKey,
        url: uploaded.url,
        previewUrl: uploaded.previewUrl,
        fileName: uploaded.fileName,
        fileSize: uploaded.fileSize,
        md5: uploaded.md5,
      };
      if (type === 'IMAGE') {
        Object.assign(content, await readImageSize(file));
      }
      if (type === 'AUDIO' || type === 'VIDEO') {
        const meta = await readMediaMetadata(file, type === 'AUDIO' ? 'audio' : 'video');
        Object.assign(content, meta);
        content.duration = meta.duration && meta.duration > 0 ? meta.duration : 1;
      }
      await sendContent(type, content, quoteMessageId);
    } finally {
      sending.value = false;
    }
  }

  /** 兼容旧调用：普通文件 */
  async function sendFile(file: File, quoteMessageId?: number) {
    await sendAttachment(file, 'FILE', quoteMessageId);
  }

  async function sendLocation(location: ImLocationContent, quoteMessageId?: number) {
    await sendContent('LOCATION', location, quoteMessageId);
  }

  return {
    connected,
    sending,
    onlineAccountIds,
    isOnline,
    applyPresence,
    loadOnlineAccounts,
    conversations,
    messages,
    activeConversationId,
    activeMessages,
    currentAccountId,
    connect,
    disconnect,
    loadConversations,
    updateConversationSettings,
    clearConversationMessages,
    removeConversation,
    startPrivateConversation,
    selectConversation,
    syncActive,
    sendMessage,
    sendAttachment,
    sendFile,
    sendLocation,
  };
});
