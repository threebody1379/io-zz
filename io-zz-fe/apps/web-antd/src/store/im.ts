import type { ImConversationDTO, ImMessageDTO, ImMessageType } from '#/api';

import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { useUserStore } from '@vben/stores';

import {
  getImConversationListApi,
  getImMessageListApi,
  getImWsTicketApi,
  markImConversationReadApi,
  sendImMessageApi,
  startImPrivateConversationApi,
  syncImMessageApi,
  uploadImFileApi,
} from '#/api';

const WS_URL = (import.meta.env.VITE_SNS_IM_WS_URL ?? '').trim();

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

export const useImStore = defineStore('im', () => {
  const connected = ref(false);
  const conversations = ref<ImConversationDTO[]>([]);
  const messages = ref<Record<number, ImMessageDTO[]>>({});
  const activeConversationId = ref<number | null>(null);

  let socket: WebSocket | null = null;
  let heartbeatTimer: number | undefined;
  let reconnectTimer: number | undefined;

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

  function applyPush(message: ImMessageDTO) {
    if (!message.id || !message.conversationId) {
      return;
    }
    const list = messages.value[message.conversationId] ?? [];
    if (list.some((item) => item.id === message.id)) {
      return;
    }
    messages.value[message.conversationId] = [...list, message].sort(
      (a, b) => (a.id ?? 0) - (b.id ?? 0),
    );
    const conversation = conversations.value.find((item) => item.id === message.conversationId);
    if (conversation) {
      conversation.lastMessageId = message.id;
      conversation.lastMessageTime = message.sendTime;
    }
    if (
      activeConversationId.value === message.conversationId &&
      message.senderId !== currentAccountId.value
    ) {
      void markImConversationReadApi({
        conversationId: message.conversationId,
        messageId: message.id,
      });
    }
  }

  async function connect() {
    if (socket && socket.readyState <= WebSocket.OPEN) {
      return;
    }
    try {
      const { ticket } = await getImWsTicketApi();
      if (!WS_URL) {
        return;
      }
      const url = `${WS_URL}${WS_URL.includes('?') ? '&' : '?'}ticket=${encodeURIComponent(ticket)}`;
      socket = new WebSocket(url);
      socket.onopen = () => {
        connected.value = true;
        startHeartbeat();
        void syncActive();
      };
      socket.onmessage = (event) => {
        try {
          const frame = JSON.parse(String(event.data)) as { cmd?: number; data?: ImMessageDTO };
          if ([3, 4, 10].includes(frame.cmd ?? 0) && frame.data) {
            applyPush(frame.data);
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
        if (reconnectTimer !== undefined) {
          window.clearTimeout(reconnectTimer);
        }
        reconnectTimer = window.setTimeout(() => void connect(), 3000);
      };
    } catch {
      connected.value = false;
    }
  }

  function disconnect() {
    if (reconnectTimer !== undefined) {
      window.clearTimeout(reconnectTimer);
      reconnectTimer = undefined;
    }
    if (heartbeatTimer !== undefined) {
      window.clearInterval(heartbeatTimer);
      heartbeatTimer = undefined;
    }
    socket?.close();
    socket = null;
    connected.value = false;
  }

  async function loadConversations() {
    conversations.value = await getImConversationListApi({ limitSize: 200 });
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

  async function sendMessage(content: string, messageType: ImMessageType = 'TEXT') {
    const id = activeConversationId.value;
    if (!id || !content.trim()) {
      return;
    }
    await sendImMessageApi({
      conversationId: id,
      messageType,
      content,
      clientMsgId: uuid(),
    });
  }

  async function sendFile(file: File) {
    const id = activeConversationId.value;
    if (!id) {
      return;
    }
    const bytes = await readFileAsBase64(file);
    const uploaded = await uploadImFileApi({
      fileName: file.name,
      contentType: file.type,
      bytes,
      bizNo: String(id),
    });
    await sendImMessageApi({
      conversationId: id,
      messageType: file.type.startsWith('image/') ? 'IMAGE' : 'FILE',
      content: file.name,
      clientMsgId: uuid(),
      ext: {
        fileKey: uploaded.fileKey,
        url: uploaded.url,
        fileName: uploaded.fileName,
        fileSize: uploaded.fileSize,
        md5: uploaded.md5,
      },
    });
  }

  return {
    connected,
    conversations,
    messages,
    activeConversationId,
    activeMessages,
    currentAccountId,
    connect,
    disconnect,
    loadConversations,
    startPrivateConversation,
    selectConversation,
    syncActive,
    sendMessage,
    sendFile,
  };
});
