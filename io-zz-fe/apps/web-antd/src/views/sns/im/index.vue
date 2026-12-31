<script setup lang="ts">
import type {
  ImAccountOption,
  ImAccountProfile,
  ImConversationDTO,
  ImConversationSettings,
  ImFavoriteDTO,
  ImGroupDTO,
  ImGroupMemberDTO,
  ImGroupMuteDuration,
  ImLocationContent,
  ImMessageDTO,
  ImMessagePinDTO,
  ImQuoteContent,
} from '#/api';

import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';
import { IconifyIcon } from '@vben/icons';

import {
  Input as AInput,
  Button,
  Drawer,
  Dropdown,
  Empty,
  message,
  Menu,
  Modal,
  Radio,
  Switch,
  Tag,
} from 'ant-design-vue';

import {
  addImGroupMembersApi,
  clearImMessagesApi,
  deleteImMessageApi,
  downloadImFileApi,
  forwardImMessagesApi,
  getImAccountOptionsApi,
  getImAccountProfileApi,
  getImFavoriteListApi,
  getImGroupListApi,
  getImGroupMembersApi,
  getImMessagePinListApi,
  imContentText,
  markImConversationUnreadApi,
  muteImGroupMemberApi,
  quitImGroupApi,
  recallImMessageApi,
  removeImGroupMembersApi,
  searchImMessagesApi,
  setImGroupMutedApi,
  toggleImFavoriteApi,
  toggleImMessagePinApi,
  upsertImConversationSettingsApi,
  upsertImGroupApi,
} from '#/api';
import { useImStore } from '#/store';
import { formatDateTime } from '#/utils/time';

import AccountPicker from './components/AccountPicker.vue';
import ChatComposer from './components/ChatComposer.vue';
import ChatMessageItem from './components/ChatMessageItem.vue';

const imStore = useImStore();
const SEARCH_TABS: { label: string; value: 'ALL' | 'AUDIO' | 'FILE' | 'IMAGE' | 'TEXT' }[] = [
  { label: '全部', value: 'ALL' },
  { label: '文字', value: 'TEXT' },
  { label: '图片', value: 'IMAGE' },
  { label: '文件', value: 'FILE' },
  { label: '语音', value: 'AUDIO' },
];
const MUTE_MENU_ITEMS = [
  { key: 'TEN_MINUTES', label: '禁言 10 分钟' },
  { key: 'ONE_HOUR', label: '禁言 1 小时' },
  { key: 'ONE_DAY', label: '禁言 1 天' },
  { key: 'PERMANENT', label: '永久禁言' },
];
const keyword = ref('');
const groupModalOpen = ref(false);
const newGroupName = ref('');
const privateModalOpen = ref(false);
const peerAccountIds = ref<number[]>([]);
const accountOptions = ref<ImAccountOption[]>([]);
const groupOptions = ref<ImGroupDTO[]>([]);
const memberModalOpen = ref(false);
const inviteTargetIds = ref<number[]>([]);
const memberManageOpen = ref(false);
const memberLoading = ref(false);
const groupMembers = ref<ImGroupMemberDTO[]>([]);
const selectedMemberId = ref<number | undefined>();
const messageListRef = ref<HTMLElement>();
const profileOpen = ref(false);
const profileLoading = ref(false);
const profile = ref<ImAccountProfile>();
const sideOpen = ref(false);
const remarkEditing = ref(false);
const remarkText = ref('');
const searchDrawerOpen = ref(false);
const searchKeyword = ref('');
const searchTab = ref<'ALL' | 'AUDIO' | 'FILE' | 'IMAGE' | 'TEXT'>('ALL');
const searchResults = ref<ImMessageDTO[]>([]);
const searchLoading = ref(false);
const selectionMode = ref(false);
const selectedMessageIds = ref<Set<number>>(new Set());
const forwardOpen = ref(false);
const forwardTargetId = ref<number | undefined>();
const forwarding = ref(false);
const quoteTarget = ref<ImQuoteContent>();
const favoriteOpen = ref(false);
const favoriteLoading = ref(false);
const favorites = ref<ImFavoriteDTO[]>([]);
const favoriteIds = ref<Set<number>>(new Set());
const contextMenu = ref<{ event: MouseEvent; message: ImMessageDTO }>();
const pinnedMessages = ref<ImMessagePinDTO[]>([]);
const pinnedIds = ref<Set<number>>(new Set());
const pinnedCurrent = computed(() => pinnedMessages.value[0]);

const selectedId = computed(() => imStore.activeConversationId);
const selectedConversation = computed(() =>
  imStore.conversations.find((item) => item.id === selectedId.value),
);
const filteredConversations = computed(() => {
  const value = keyword.value.trim().toLowerCase();
  const list = value
    ? imStore.conversations.filter((item) => conversationTitle(item).toLowerCase().includes(value))
    : [...imStore.conversations];
  return list.sort((a, b) => {
    const pinnedDiff = Number(Boolean(b.pinned)) - Number(Boolean(a.pinned));
    if (pinnedDiff) {
      return pinnedDiff;
    }
    return Date.parse(b.lastMessageTime || '') - Date.parse(a.lastMessageTime || '');
  });
});
const accountMap = computed(() => new Map(accountOptions.value.map((item) => [item.id, item])));
const groupMap = computed(() => new Map(groupOptions.value.map((item) => [item.id, item])));
const inviteExcludeIds = computed(() => [
  imStore.currentAccountId,
  ...groupMembers.value
    .map((item) => item.accountId)
    .filter((id): id is number => id != null),
]);
const messageRows = computed(() => {
  let previous: ImMessageDTO | undefined;
  return imStore.activeMessages.map((current) => {
    const currentTime = current.sendTime ? Date.parse(current.sendTime) : 0;
    const previousTime = previous?.sendTime ? Date.parse(previous.sendTime) : 0;
    const showTime = !previousTime || currentTime - previousTime > 5 * 60 * 1000;
    previous = current;
    return { message: current, showTime };
  });
});
const profileOnline = computed(() =>
  profile.value?.id ? imStore.isOnline(profile.value.id) : false,
);
const profileAvatarText = computed(() =>
  String(profile.value?.nickName || profile.value?.accountName || '?').slice(0, 1).toUpperCase(),
);
const isGroup = computed(() => selectedConversation.value?.type === 'GROUP');
// 会话列表字段可能滞后于群列表，群主 ID 双源回退
const resolvedOwnerId = computed(
  () =>
    selectedConversation.value?.groupOwnerId
    ?? groupMap.value.get(selectedConversation.value?.groupId ?? 0)?.ownerId,
);
const ownerDisplayName = computed(() => {
  const id = resolvedOwnerId.value;
  if (!id) {
    return '未知';
  }
  const account = accountMap.value.get(id);
  return account?.nickName || account?.accountName || `账号 ${id}`;
});
const isGroupOwner = computed(
  () => isGroup.value && resolvedOwnerId.value === imStore.currentAccountId,
);
const memberMuted = computed(() => {
  const until = selectedConversation.value?.memberMuteUntil;
  return until ? Date.parse(until) > Date.now() : false;
});
const groupNotice = computed(() => {
  const conversation = selectedConversation.value;
  if (conversation?.type !== 'GROUP') {
    return '';
  }
  if (memberMuted.value) {
    return '你已被禁言，暂时无法发言';
  }
  if (conversation.groupMuted && !isGroupOwner.value) {
    return '本群已开启全员禁言，仅群主可以发言';
  }
  return '';
});
const composerDisabled = computed(
  () => !selectedId.value || Boolean(selectedConversation.value?.blocked) || Boolean(groupNotice.value),
);
const filteredSearchResults = computed(() =>
  searchTab.value === 'ALL'
    ? searchResults.value
    : searchResults.value.filter((item) => item.messageType === searchTab.value),
);

onMounted(async () => {
  const [accounts, groups] = await Promise.allSettled([
    getImAccountOptionsApi(),
    getImGroupListApi({ limitSize: 200 }),
  ]);
  if (accounts.status === 'fulfilled') {
    accountOptions.value = accounts.value;
  }
  if (groups.status === 'fulfilled') {
    groupOptions.value = groups.value;
  }
  await imStore.loadConversations();
  void imStore.loadOnlineAccounts();
  void loadFavorites();
  if (selectedId.value) {
    void loadPinnedMessages();
  }
  imStore.connect();
  document.addEventListener('click', closeContextMenu);
  document.addEventListener('keydown', onContextKeydown);
});

onUnmounted(() => {
  imStore.disconnect();
  document.removeEventListener('click', closeContextMenu);
  document.removeEventListener('keydown', onContextKeydown);
});

watch(
  () => imStore.activeMessages.length,
  () => {
    void nextTick(scrollToBottom);
  },
);

watch(
  () => [selectedId.value, isGroup.value] as const,
  ([id, group]) => {
    if (id && group) {
      void loadGroupMembers();
    } else {
      groupMembers.value = [];
      selectedMemberId.value = undefined;
    }
  },
  { immediate: true },
);

watch(selectedId, () => {
  closeContextMenu();
  quoteTarget.value = undefined;
  exitSelection();
  pinnedMessages.value = [];
  pinnedIds.value = new Set();
  if (selectedId.value) {
    void loadPinnedMessages();
  }
});

function scrollToBottom() {
  const element = messageListRef.value;
  if (element) {
    element.scrollTop = element.scrollHeight;
  }
}

function conversationTitle(item: ImConversationDTO) {
  if (item.type === 'GROUP') {
    return groupMap.value.get(item.groupId ?? 0)?.name || `群聊 #${item.groupId}`;
  }
  const peerId =
    item.accountA === imStore.currentAccountId ? item.accountB : item.accountA;
  const peer = accountMap.value.get(peerId ?? 0);
  return item.remark || peer?.nickName || peer?.accountName || `会话 #${item.id}`;
}

function conversationAvatar(item: ImConversationDTO) {
  const title = conversationTitle(item);
  return title.slice(0, 1).toUpperCase();
}

function conversationPeerId(item: ImConversationDTO) {
  if (item.type !== 'PRIVATE') {
    return undefined;
  }
  return item.accountA === imStore.currentAccountId ? item.accountB : item.accountA;
}

function conversationOnline(item: ImConversationDTO) {
  const peerId = conversationPeerId(item);
  return peerId ? imStore.isOnline(peerId) : false;
}

function handleConversationAvatar(item: ImConversationDTO) {
  const peerId = conversationPeerId(item);
  if (peerId) {
    void handleAvatarClick(peerId);
  }
}

function messagePreview(item?: ImMessageDTO) {
  if (!item) {
    return '暂无消息';
  }
  if (item.messageType === 'RECALL') {
    return imContentText(item) || '撤回了一条消息';
  }
  if (item.messageType === 'TEXT' || item.messageType === 'LINK' || item.messageType === 'LOCATION') {
    return imContentText(item) || '消息';
  }
  const labels: Record<string, string> = {
    IMAGE: '[图片]',
    FILE: '[文件]',
    AUDIO: '[语音]',
    VIDEO: '[视频]',
    SYSTEM: '[系统提示]',
  };
  return labels[item.messageType || ''] || '[消息]';
}

function lastMessage(item: ImConversationDTO) {
  return imStore.messages[item.id ?? 0]?.find((row) => row.id === item.lastMessageId);
}

async function handleSelect(conversation: ImConversationDTO) {
  await imStore.selectConversation(conversation.id!);
  await nextTick(scrollToBottom);
}

async function handleSendText(content: string) {
  try {
    await imStore.sendMessage(content, quoteTarget.value?.messageId);
    quoteTarget.value = undefined;
  } catch {
    message.error('发送失败');
  }
}

async function handleAttachment(payload: { file: File; type: 'AUDIO' | 'FILE' | 'IMAGE' | 'VIDEO' }) {
  if (payload.file.size > 20 * 1024 * 1024) {
    message.error('单文件不能超过 20MB');
    return;
  }
  try {
    await imStore.sendAttachment(payload.file, payload.type, quoteTarget.value?.messageId);
    quoteTarget.value = undefined;
  } catch {
    message.error('上传或发送失败');
  }
}

async function handleLocation(payload: ImLocationContent) {
  try {
    await imStore.sendLocation(payload, quoteTarget.value?.messageId);
    quoteTarget.value = undefined;
  } catch {
    message.error('发送位置失败');
  }
}

async function refreshAccountOptions() {
  try {
    accountOptions.value = await getImAccountOptionsApi();
  } catch {
    message.error('加载账号列表失败');
  }
}

async function openPrivateModal() {
  peerAccountIds.value = [];
  privateModalOpen.value = true;
  await refreshAccountOptions();
}

async function openInviteModal() {
  inviteTargetIds.value = [];
  memberModalOpen.value = true;
  await refreshAccountOptions();
}

async function startPrivateChat() {
  const peerId = peerAccountIds.value[0];
  if (!peerId || peerId <= 0) {
    message.warning('请选择要聊天的人');
    return;
  }
  try {
    await imStore.startPrivateConversation(peerId);
    privateModalOpen.value = false;
    message.success('已打开单聊会话');
  } catch {
    message.error('发起单聊失败，请确认账号存在且属于同一租户');
  }
}

async function handleAvatarClick(senderId: number) {
  if (!senderId) {
    return;
  }
  profileOpen.value = true;
  profileLoading.value = true;
  profile.value = undefined;
  try {
    const data = await getImAccountProfileApi(senderId);
    profile.value = data;
    if (data.id) {
      imStore.applyPresence({ accountId: data.id, online: data.online });
    }
  } catch {
    message.error('加载账号资料失败');
  } finally {
    profileLoading.value = false;
  }
}

async function handleRecall(msg: ImMessageDTO) {
  if (!msg.id) {
    return;
  }
  try {
    await recallImMessageApi(msg.id);
    await imStore.selectConversation(msg.conversationId!);
  } catch {
    message.error('撤回失败，请确认消息在 5 分钟内且由自己发送');
  }
}

function messageSummary(msg: ImMessageDTO) {
  const text = imContentText(msg);
  const labels: Record<string, string> = {
    AUDIO: '[语音]',
    FILE: '[文件]',
    IMAGE: '[图片]',
    LINK: '[链接]',
    LOCATION: '[位置]',
    VIDEO: '[视频]',
  };
  const prefix = labels[msg.messageType || ''];
  return prefix ? `${prefix} ${text}`.trim() : text || '[消息]';
}

function handleQuote(msg: ImMessageDTO) {
  if (!msg.id) {
    return;
  }
  quoteTarget.value = {
    messageId: msg.id,
    messageType: msg.messageType,
    senderName: msg.senderName || String(msg.senderId || '未知'),
    summary: messageSummary(msg),
  };
}

function exitSelection() {
  selectionMode.value = false;
  selectedMessageIds.value = new Set();
}

function toggleSelection(msg: ImMessageDTO) {
  if (!msg.id) {
    return;
  }
  const next = new Set(selectedMessageIds.value);
  if (next.has(msg.id)) {
    next.delete(msg.id);
  } else {
    next.add(msg.id);
  }
  selectedMessageIds.value = next;
}

function selectAllMessages() {
  const ids = imStore.activeMessages
    .map((item) => item.id)
    .filter((id): id is number => Boolean(id));
  selectedMessageIds.value =
    ids.length === selectedMessageIds.value.size ? new Set() : new Set(ids);
}

function openForwardModal(msg?: ImMessageDTO) {
  if (msg?.id) {
    selectedMessageIds.value = new Set([msg.id]);
  }
  if (selectedMessageIds.value.size === 0) {
    message.warning('请先选择要转发的消息');
    return;
  }
  forwardTargetId.value =
    imStore.conversations.find((item) => item.id !== selectedId.value)?.id ?? selectedId.value ?? undefined;
  forwardOpen.value = true;
}

async function confirmForward() {
  const messageIds = [...selectedMessageIds.value];
  if (!forwardTargetId.value || messageIds.length === 0) {
    message.warning('请选择转发目标会话');
    return;
  }
  forwarding.value = true;
  try {
    await forwardImMessagesApi({
      messageIds,
      targetConversationId: forwardTargetId.value,
    });
    message.success(`已转发 ${messageIds.length} 条消息`);
    forwardOpen.value = false;
    exitSelection();
  } catch {
    message.error('转发失败');
  } finally {
    forwarding.value = false;
  }
}

async function loadFavorites() {
  try {
    favorites.value = await getImFavoriteListApi();
    favoriteIds.value = new Set(
      favorites.value.map((item) => item.messageId).filter((id): id is number => Boolean(id)),
    );
  } catch {
    // 收藏标识加载失败不阻塞聊天，保留已有状态
  }
}

async function openFavorites() {
  favoriteOpen.value = true;
  favoriteLoading.value = true;
  try {
    await loadFavorites();
  } finally {
    favoriteLoading.value = false;
  }
}

async function handleToggleFavorite(messageId?: number) {
  if (!messageId) {
    return;
  }
  try {
    const favorited = await toggleImFavoriteApi(messageId);
    const next = new Set(favoriteIds.value);
    if (favorited) {
      next.add(messageId);
    } else {
      next.delete(messageId);
    }
    favoriteIds.value = next;
    message.success(favorited ? '已收藏' : '已取消收藏');
    if (favoriteOpen.value) {
      void loadFavorites();
    }
  } catch {
    message.error('收藏操作失败');
  }
}

async function handleDownload(msg: ImMessageDTO) {
  if (!msg.id) {
    return;
  }
  try {
    await downloadImFileApi(msg.id);
  } catch {
    // 请求层已统一提示错误
  }
}

interface ContextMenuItem {
  action: () => void;
  danger?: boolean;
  key: string;
  label: string;
}

function closeContextMenu() {
  contextMenu.value = undefined;
}

function onContextKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') {
    closeContextMenu();
  }
}

function isSendableMessage(msg: ImMessageDTO) {
  return msg.messageType !== 'SYSTEM' && msg.messageType !== 'RECALL';
}

function canRecallMessage(msg: ImMessageDTO) {
  if (!msg.id || !isMine(msg) || !isSendableMessage(msg)) {
    return false;
  }
  const sendTime = msg.sendTime ? Date.parse(msg.sendTime) : 0;
  return !sendTime || Date.now() - sendTime <= 5 * 60 * 1000;
}

function canDownloadMessage(msg: ImMessageDTO) {
  return ['AUDIO', 'FILE', 'IMAGE', 'VIDEO'].includes(msg.messageType || '')
    && Boolean((msg.content as { url?: string } | undefined)?.url);
}

function handleContextMenu(payload: { event: MouseEvent; message: ImMessageDTO }) {
  closeContextMenu();
  contextMenu.value = payload;
}

function runContextAction(item: ContextMenuItem) {
  closeContextMenu();
  item.action();
}

const contextMenuItems = computed<ContextMenuItem[]>(() => {
  const msg = contextMenu.value?.message;
  if (!msg) {
    return [];
  }
  const items: ContextMenuItem[] = [];
  if (msg.id) {
    items.push({ key: 'copy', label: '复制', action: () => void handleCopyMessage(msg) });
    items.push({ key: 'multi', label: '多选', action: () => handleMultiSelectFromMenu(msg) });
  }
  if (canRecallMessage(msg)) {
    items.push({ key: 'recall', label: '撤回', action: () => void handleRecall(msg) });
  }
  if (msg.id && isSendableMessage(msg)) {
    items.push({ key: 'quote', label: '引用', action: () => handleQuote(msg) });
    items.push({ key: 'forward', label: '转发', action: () => openForwardModal(msg) });
  }
  if (msg.id) {
    items.push({
      key: 'favorite',
      label: favoriteIds.value.has(msg.id) ? '取消收藏' : '收藏',
      action: () => void handleToggleFavorite(msg.id),
    });
  }
  if (msg.id && isSendableMessage(msg)) {
    items.push({
      key: 'pin',
      label: pinnedIds.value.has(msg.id) ? '取消置顶' : '置顶',
      action: () => void handleTogglePin(msg),
    });
  }
  if (canDownloadMessage(msg)) {
    items.push({ key: 'download', label: '下载', action: () => void handleDownload(msg) });
  }
  if (msg.id) {
    items.push({
      key: 'delete',
      label: '删除',
      danger: true,
      action: () => void handleDeleteMessage(msg),
    });
  }
  return items;
});

const contextMenuStyle = computed(() => {
  const event = contextMenu.value?.event;
  if (!event) {
    return {};
  }
  const menuHeight = contextMenuItems.value.length * 46 + 16;
  return {
    left: `${Math.max(8, Math.min(event.clientX, window.innerWidth - 188))}px`,
    top: `${Math.max(8, Math.min(event.clientY, window.innerHeight - menuHeight - 8))}px`,
  };
});

async function handleCopyMessage(msg: ImMessageDTO) {
  const text = imContentText(msg) || messageSummary(msg);
  try {
    await navigator.clipboard.writeText(text);
    message.success('已复制');
  } catch {
    message.error('复制失败');
  }
}

function handleMultiSelectFromMenu(msg: ImMessageDTO) {
  selectionMode.value = true;
  selectedMessageIds.value = new Set(msg.id ? [msg.id] : []);
}

async function loadPinnedMessages() {
  const id = selectedId.value;
  if (!id) {
    return;
  }
  try {
    pinnedMessages.value = await getImMessagePinListApi(id);
    pinnedIds.value = new Set(
      pinnedMessages.value.map((item) => item.messageId).filter((id): id is number => Boolean(id)),
    );
  } catch {
    // 置顶加载失败不阻塞聊天
  }
}

async function handleTogglePin(msg: ImMessageDTO) {
  if (!msg.id) {
    return;
  }
  try {
    const pinned = await toggleImMessagePinApi(msg.id);
    const next = new Set(pinnedIds.value);
    if (pinned) {
      next.add(msg.id);
    } else {
      next.delete(msg.id);
    }
    pinnedIds.value = next;
    message.success(pinned ? '已置顶' : '已取消置顶');
    await loadPinnedMessages();
  } catch {
    message.error('置顶操作失败');
  }
}

async function handleDeleteMessage(msg: ImMessageDTO) {
  if (!msg.id || !msg.conversationId) {
    return;
  }
  try {
    await deleteImMessageApi({
      conversationId: msg.conversationId,
      deleteType: 'MESSAGE',
      messageId: msg.id,
    });
    message.success('已删除');
    await imStore.selectConversation(msg.conversationId);
    await loadPinnedMessages();
  } catch {
    message.error('删除失败');
  }
}

async function locateFavorite(item: ImFavoriteDTO) {
  if (!item.messageId) {
    return;
  }
  favoriteOpen.value = false;
  const conversation = imStore.conversations.find((row) => row.id === item.conversationId);
  if (conversation && conversation.id !== selectedId.value) {
    await handleSelect(conversation);
  }
  await nextTick();
  document
    .querySelector(`[data-message-id="${item.messageId}"]`)
    ?.scrollIntoView({ behavior: 'smooth', block: 'center' });
}

async function handleUnread(conversation: ImConversationDTO) {
  if (!conversation.id) {
    return;
  }
  try {
    await markImConversationUnreadApi(conversation.id);
    await imStore.loadConversations();
  } catch {
    message.error('标记未读失败');
  }
}

async function updateSettings(patch: Partial<ImConversationSettings>) {
  const id = selectedConversation.value?.id;
  if (!id) {
    return;
  }
  try {
    const data = await upsertImConversationSettingsApi({ conversationId: id, ...patch });
    imStore.updateConversationSettings(id, data);
    message.success('设置已保存');
  } catch {
    message.error('设置保存失败');
  }
}

function toggleSide() {
  sideOpen.value = !sideOpen.value;
}

function setMuted(value: unknown) {
  void updateSettings({ muted: Boolean(value) });
}

function setPinned(value: unknown) {
  void updateSettings({ pinned: Boolean(value) });
}

function setBlocked(value: unknown) {
  void updateSettings({ blocked: Boolean(value) });
}

async function setGroupMuted(value: unknown) {
  const groupId = selectedConversation.value?.groupId;
  if (!groupId || !isGroupOwner.value) {
    return;
  }
  try {
    await setImGroupMutedApi({ groupId, muted: Boolean(value) });
    await imStore.loadConversations();
    message.success('已保存');
  } catch {
    message.error('全员禁言设置失败');
  }
}

function memberName(member: ImGroupMemberDTO) {
  const account = accountMap.value.get(member.accountId ?? 0);
  return account?.nickName || account?.accountName || `账号 ${member.accountId}`;
}

function isMemberOwner(member: ImGroupMemberDTO) {
  return member.accountId === resolvedOwnerId.value;
}

const selectedMember = computed(() =>
  groupMembers.value.find((item) => item.accountId === selectedMemberId.value),
);
const selectedMemberMenu = computed(() =>
  selectedMember.value ? muteMenu(selectedMember.value) : { items: MUTE_MENU_ITEMS, onClick: () => {} },
);

function memberMutedNow(member: ImGroupMemberDTO) {
  const until = member.muteUntil;
  return until ? Date.parse(until) > Date.now() : false;
}

function muteMenu(member: ImGroupMemberDTO) {
  return {
    items: MUTE_MENU_ITEMS,
    onClick: ({ key }: { key: number | string }) => {
      void handleMemberMute(member, String(key) as ImGroupMuteDuration);
    },
  };
}

async function loadGroupMembers() {
  const groupId = selectedConversation.value?.groupId;
  if (!groupId) {
    return;
  }
  memberLoading.value = true;
  try {
    const members = await getImGroupMembersApi(groupId);
    groupMembers.value = members;
    if (!members.some((item) => item.accountId === selectedMemberId.value)) {
      selectedMemberId.value = members.find((item) => !isMemberOwner(item))?.accountId;
    }
  } catch {
    message.error('加载群成员失败');
  } finally {
    memberLoading.value = false;
  }
}

async function openMemberManage() {
  memberManageOpen.value = true;
  await loadGroupMembers();
}

async function handleMemberMute(member: ImGroupMemberDTO, duration: ImGroupMuteDuration) {
  const groupId = selectedConversation.value?.groupId;
  if (!groupId || !member.accountId) {
    return;
  }
  try {
    await muteImGroupMemberApi({ groupId, accountId: member.accountId, duration });
    message.success('禁言设置已保存');
    await loadGroupMembers();
    if (member.accountId === imStore.currentAccountId) {
      await imStore.loadConversations();
    }
  } catch {
    message.error('禁言设置失败');
  }
}

function handleInviteMember() {
  void openInviteModal();
}

function handleRemoveSelected() {
  if (selectedMember.value) {
    handleRemoveMember(selectedMember.value);
  }
}

function handleUnmuteSelected() {
  if (selectedMember.value) {
    void handleMemberMute(selectedMember.value, 'NONE');
  }
}

function handleRemoveMember(member: ImGroupMemberDTO) {
  const groupId = selectedConversation.value?.groupId;
  if (!groupId || !member.accountId) {
    return;
  }
  Modal.confirm({
    title: '移出群聊',
    content: `确认将“${memberName(member)}”移出群聊吗？`,
    okText: '确定',
    cancelText: '取消',
    okType: 'danger',
    onOk: async () => {
      try {
        await removeImGroupMembersApi({ groupId, accountIds: [member.accountId!] });
        await loadGroupMembers();
        await imStore.loadConversations();
        message.success('已移出群聊');
      } catch {
        message.error('移出成员失败');
      }
    },
  });
}

function handleQuitGroup() {
  const groupId = selectedConversation.value?.groupId;
  if (!groupId || isGroupOwner.value) {
    return;
  }
  const title = conversationTitle(selectedConversation.value);
  Modal.confirm({
    title: '退出群聊',
    content: `确认退出“${title}”吗？退出后将不再收到该群消息。`,
    okText: '确定',
    cancelText: '取消',
    okType: 'danger',
    onOk: async () => {
      try {
        await quitImGroupApi(groupId);
        sideOpen.value = false;
        memberManageOpen.value = false;
        imStore.removeConversation(selectedId.value!);
        message.success('已退出群聊');
      } catch {
        message.error('退出群聊失败');
      }
    },
  });
}

function startRemarkEdit() {
  remarkText.value = selectedConversation.value?.remark || '';
  remarkEditing.value = true;
}

async function saveRemark() {
  if (!remarkEditing.value) {
    return;
  }
  remarkEditing.value = false;
  await updateSettings({ remark: remarkText.value.trim() });
}

function openSearchDrawer() {
  searchKeyword.value = '';
  searchResults.value = [];
  searchTab.value = 'ALL';
  searchDrawerOpen.value = true;
}

async function handleSearch() {
  const id = selectedConversation.value?.id;
  const keywordValue = searchKeyword.value.trim();
  if (!id || !keywordValue) {
    return;
  }
  searchLoading.value = true;
  try {
    searchResults.value = await searchImMessagesApi({
      conversationId: id,
      keyword: keywordValue,
      limitSize: 100,
    });
  } catch {
    message.error('查找失败');
  } finally {
    searchLoading.value = false;
  }
}

async function locateMessage(row: ImMessageDTO) {
  if (!row.id) {
    return;
  }
  searchDrawerOpen.value = false;
  await nextTick();
  document
    .querySelector(`[data-message-id="${row.id}"]`)
    ?.scrollIntoView({ behavior: 'smooth', block: 'center' });
}

function handleClearMessages() {
  const id = selectedConversation.value?.id;
  if (!id) {
    return;
  }
  Modal.confirm({
    title: '清空聊天记录',
    content: `确认清空与“${conversationTitle(selectedConversation.value)}”的聊天记录吗？仅清空你自己的记录，不影响对方`,
    okText: '确定',
    cancelText: '取消',
    okType: 'danger',
    onOk: async () => {
      try {
        await clearImMessagesApi(id);
        imStore.clearConversationMessages(id);
        message.success('已清空聊天记录');
      } catch {
        message.error('清空失败');
      }
    },
  });
}

async function createGroup() {
  if (!newGroupName.value.trim()) {
    return;
  }
  try {
    await upsertImGroupApi({ name: newGroupName.value.trim() });
    message.success('群聊已创建');
    groupModalOpen.value = false;
    newGroupName.value = '';
    groupOptions.value = await getImGroupListApi({ limitSize: 200 });
    await imStore.loadConversations();
  } catch {
    message.error('创建群聊失败');
  }
}

async function addMembers() {
  const ids = inviteTargetIds.value.filter((id) => Number.isFinite(id) && id > 0);
  if (!selectedConversation.value?.groupId || ids.length === 0) {
    message.warning('请选择要邀请的账号');
    return;
  }
  try {
    await addImGroupMembersApi({ groupId: selectedConversation.value.groupId, accountIds: ids });
    message.success('已添加成员');
    memberModalOpen.value = false;
    inviteTargetIds.value = [];
    await loadGroupMembers();
  } catch {
    message.error('添加成员失败，请检查人数上限与账号归属');
  }
}

function isMine(msg: ImMessageDTO) {
  return msg.senderId === imStore.currentAccountId;
}
</script>

<template>
  <Page>
    <div class="flex h-[calc(100vh-180px)] min-h-[560px] gap-3">
      <div class="flex w-[260px] shrink-0 flex-col overflow-hidden rounded-lg border border-border bg-card">
        <div class="flex items-center justify-between border-b border-border px-3 py-3">
          <span class="text-sm font-semibold">消息</span>
          <Tag :color="imStore.connected ? 'green' : 'default'">
            {{ imStore.connected ? '已连接' : '连接中' }}
          </Tag>
        </div>
        <div class="flex items-center gap-2 px-3 py-2">
          <AInput v-model:value="keyword" allow-clear placeholder="搜索会话" class="min-w-0 flex-1">
            <template #prefix>
              <IconifyIcon icon="lucide:search" class="text-base text-text-tertiary" />
            </template>
          </AInput>
          <Dropdown trigger="click" placement="bottomRight">
            <button
              type="button"
              title="发起聊天 / 创建群聊"
              class="flex size-10 shrink-0 items-center justify-center rounded-full bg-primary/10 text-primary transition hover:bg-primary/20"
            >
              <IconifyIcon icon="lucide:plus" class="text-xl" />
            </button>
            <template #overlay>
              <Menu>
                <Menu.Item key="private" @click="openPrivateModal">发起聊天</Menu.Item>
                <Menu.Item key="group" @click="groupModalOpen = true">创建群聊</Menu.Item>
              </Menu>
            </template>
          </Dropdown>
        </div>
        <div class="flex-1 overflow-auto">
          <div
            v-for="item in filteredConversations"
            :key="item.id"
            role="button"
            tabindex="0"
            class="group flex w-full cursor-pointer items-center gap-2 border-b border-border px-3 py-3 text-left hover:bg-muted"
            :class="item.id === selectedId ? 'bg-primary/10' : ''"
            @click="handleSelect(item)"
            @keydown.enter="handleSelect(item)"
          >
            <div
              class="relative flex size-10 shrink-0 items-center justify-center rounded-full bg-primary/10 text-sm font-medium text-primary"
              :class="conversationPeerId(item) ? 'cursor-pointer hover:ring-2 hover:ring-primary' : ''"
              :title="conversationPeerId(item) ? '查看账号资料' : undefined"
              @click.stop="handleConversationAvatar(item)"
            >
              {{ conversationAvatar(item) }}
              <span
                v-if="conversationOnline(item)"
                class="absolute bottom-0 right-0 size-2.5 rounded-full bg-green-500 ring-2 ring-card"
              ></span>
              <span
                v-if="item.pinned"
                class="absolute right-0 top-0 flex size-4 items-center justify-center rounded-bl bg-primary text-[8px] text-white"
                title="该会话已置顶"
              >
                顶
              </span>
            </div>
            <div class="min-w-0 flex-1">
              <div class="flex items-center gap-2">
                <span class="min-w-0 flex-1 truncate text-sm font-medium">
                  {{ conversationTitle(item) }}
                </span>
                <span
                  v-if="(item.unreadCount ?? 0) > 0 && !item.muted"
                  class="shrink-0 rounded-full bg-primary px-1.5 text-[10px] leading-4 text-white"
                >
                  {{ item.unreadCount }}
                </span>
                <span class="shrink-0 text-[11px] text-text-tertiary">
                  {{ item.lastMessageTime ? formatDateTime(item.lastMessageTime).slice(5, 16) : '' }}
                </span>
              </div>
              <div class="mt-1 flex items-center gap-2">
                <span class="min-w-0 flex-1 truncate text-xs text-text-tertiary">
                  {{ messagePreview(lastMessage(item)) }}
                </span>
                <span
                  v-if="item.muted"
                  class="flex size-4 shrink-0 items-center justify-center rounded-full bg-muted text-[9px] text-text-tertiary"
                  title="消息免打扰"
                >
                  静
                </span>
                <button
                  type="button"
                  title="撤销已读 / 标记未读"
                  class="shrink-0 text-[10px] text-text-tertiary opacity-0 hover:underline group-hover:opacity-100"
                  @click.stop="handleUnread(item)"
                >
                  标为未读
                </button>
              </div>
            </div>
          </div>
          <Empty v-if="filteredConversations.length === 0" description="暂无会话" :image-size="48" />
        </div>
      </div>

      <div class="flex min-w-0 flex-1 overflow-hidden rounded-lg border border-border bg-card">
        <div class="flex min-w-0 flex-1 flex-col">
          <div class="flex items-center justify-between border-b border-border px-4 py-3">
            <div class="flex min-w-0 items-center gap-2">
              <span class="truncate text-sm font-semibold">
                {{ selectedConversation ? conversationTitle(selectedConversation) : '请选择会话' }}
              </span>
              <Tag v-if="selectedConversation" color="blue">
                {{ selectedConversation.type === 'GROUP' ? '群聊' : '单聊' }}
              </Tag>
              <Tag
                v-if="selectedConversation && selectedConversation.type === 'PRIVATE'"
                :color="conversationOnline(selectedConversation) ? 'green' : 'default'"
              >
                {{ conversationOnline(selectedConversation) ? '在线' : '离线' }}
              </Tag>
            </div>
            <div class="flex shrink-0 items-center gap-2">
              <button
                type="button"
                class="rounded px-2 py-1 text-xs text-text-tertiary hover:bg-muted hover:text-primary"
                @click="openFavorites"
              >
                我的收藏
              </button>
              <button
                v-if="selectedConversation"
                type="button"
                class="rounded px-2 py-1 text-xs hover:bg-muted"
                :class="selectionMode ? 'text-primary' : 'text-text-tertiary'"
                @click="selectionMode ? exitSelection() : (selectionMode = true)"
              >
                {{ selectionMode ? '退出多选' : '多选' }}
              </button>
              <button
                v-if="selectedConversation"
                type="button"
                :title="selectedConversation.type === 'GROUP' ? '群聊设置' : '聊天信息'"
                class="flex size-8 items-center justify-center rounded text-lg text-text-tertiary hover:bg-muted hover:text-primary"
                :class="sideOpen ? 'bg-muted text-primary' : ''"
                @click="toggleSide"
              >
                ⋯
              </button>
            </div>
          </div>

          <div
            v-if="selectedConversation?.blocked"
            class="flex items-center justify-between border-b border-border bg-muted/50 px-4 py-2 text-xs text-text-tertiary"
          >
            <span>已将该用户加入黑名单，无法发送消息；对方的消息也不会推送给你。</span>
            <button type="button" class="shrink-0 text-primary hover:underline" @click="setBlocked(false)">
              移出黑名单
            </button>
          </div>

          <div
            v-if="groupNotice"
            class="border-b border-border bg-muted/50 px-4 py-2 text-xs text-text-tertiary"
          >
            {{ groupNotice }}
          </div>

          <div
            v-if="selectionMode"
            class="flex items-center gap-3 border-b border-border bg-primary/5 px-4 py-2 text-xs"
          >
            <span class="text-primary">已选择 {{ selectedMessageIds.size }} 条消息</span>
            <button type="button" class="text-text-tertiary hover:text-primary hover:underline" @click="selectAllMessages">
              全选 / 取消
            </button>
            <button
              type="button"
              class="text-primary hover:underline"
              :disabled="selectedMessageIds.size === 0"
              @click="openForwardModal()"
            >
              转发
            </button>
            <button type="button" class="ml-auto text-text-tertiary hover:underline" @click="exitSelection">
              取消
            </button>
          </div>

          <div
            v-if="pinnedCurrent"
            class="flex items-center gap-2 border-b border-border bg-amber-50 px-4 py-2 text-xs"
          >
            <span class="shrink-0 text-amber-600">📌 置顶</span>
            <span class="min-w-0 flex-1 truncate text-text-secondary">
              {{ pinnedCurrent.senderName }}：{{ messageSummary(pinnedCurrent as ImMessageDTO) }}
            </span>
            <button
              type="button"
              class="shrink-0 text-text-tertiary hover:text-primary hover:underline"
              @click="handleTogglePin({ id: pinnedCurrent.messageId } as ImMessageDTO)"
            >
              取消置顶
            </button>
          </div>

          <div
            ref="messageListRef"
            class="min-h-0 flex-1 space-y-2 overflow-auto bg-muted/30 px-4 py-4"
            @scroll.passive="closeContextMenu"
          >
            <ChatMessageItem
              v-for="row in messageRows"
              :key="row.message.id || row.message.clientMsgId"
              :message="row.message"
              :mine="isMine(row.message)"
              :group="selectedConversation?.type === 'GROUP'"
              :online="imStore.isOnline(row.message.senderId)"
              :show-time="row.showTime"
              :favorited="Boolean(row.message.id && favoriteIds.has(row.message.id))"
              :pinned="Boolean(row.message.id && pinnedIds.has(row.message.id))"
              :menu-active="contextMenu?.message.id === row.message.id"
              :selectable="selectionMode"
              :selected="Boolean(row.message.id && selectedMessageIds.has(row.message.id))"
              @avatar-click="handleAvatarClick"
              @contextmenu="handleContextMenu"
              @select="toggleSelection"
            />
            <Empty v-if="messageRows.length === 0" description="暂无消息，发送一条开始聊天吧" :image-size="56" />
          </div>

          <ChatComposer
            :disabled="composerDisabled"
            :busy="imStore.sending"
            :quote="quoteTarget"
            @clear-quote="quoteTarget = undefined"
            @text="handleSendText"
            @attachment="handleAttachment"
            @location="handleLocation"
          />
        </div>

        <aside
          v-if="sideOpen && selectedConversation"
          class="flex w-[265px] shrink-0 flex-col gap-3 overflow-auto border-l border-border bg-muted/40 p-3"
        >
          <div class="flex items-center gap-3 rounded-[10px] border border-border bg-card p-4 shadow-sm">
            <div
              class="flex size-12 shrink-0 items-center justify-center rounded-full bg-primary text-lg font-medium text-white"
            >
              {{ conversationAvatar(selectedConversation) }}
            </div>
            <div class="min-w-0 flex-1">
              <div class="truncate text-sm font-semibold">
                {{ conversationTitle(selectedConversation) }}
              </div>
              <div class="truncate text-[11px] text-text-tertiary">
                {{
                  isGroup
                    ? `群聊 · 群主：${ownerDisplayName}${isGroupOwner ? '（我）' : ''}`
                    : conversationPeerId(selectedConversation)
                }}
              </div>
            </div>
            <span
              v-if="!isGroup"
              class="size-2 shrink-0 rounded-full"
              :class="conversationOnline(selectedConversation) ? 'bg-green-500' : 'bg-text-tertiary'"
              :title="conversationOnline(selectedConversation) ? '在线' : '离线'"
            ></span>
          </div>

          <div class="rounded-[10px] border border-border bg-card px-3 py-1 shadow-sm">
            <div class="flex items-center justify-between border-b border-border py-2">
              <span class="text-sm font-medium">消息免打扰</span>
              <Switch :checked="Boolean(selectedConversation.muted)" size="small" @change="setMuted" />
            </div>
            <div class="flex items-center justify-between border-b border-border py-2">
              <span class="text-sm font-medium">会话置顶</span>
              <Switch :checked="Boolean(selectedConversation.pinned)" size="small" @change="setPinned" />
            </div>
            <div
              v-if="isGroup"
              class="flex items-center justify-between border-b border-border py-2"
              :title="isGroupOwner ? '开启后仅群主可以发言' : '仅群主可设置'"
            >
              <span class="text-sm font-medium" :class="selectedConversation.groupMuted ? 'text-red-500' : ''">
                全员禁言
              </span>
              <Switch
                :checked="Boolean(selectedConversation.groupMuted)"
                :disabled="!isGroupOwner"
                size="small"
                @change="setGroupMuted"
              />
            </div>
            <div v-if="!isGroup" class="flex items-center justify-between py-2">
              <span class="text-sm font-medium" :class="selectedConversation.blocked ? 'text-red-500' : ''">
                加入黑名单
              </span>
              <Switch :checked="Boolean(selectedConversation.blocked)" size="small" @change="setBlocked" />
            </div>
          </div>

          <div v-if="isGroup" class="rounded-[10px] border border-border bg-card px-3 py-3 shadow-sm">
            <div class="mb-3 flex items-center justify-between">
              <span class="text-sm font-semibold">群成员</span>
              <button
                type="button"
                class="text-xs text-primary hover:underline"
                @click="openMemberManage"
              >
                查看全部{{ groupMembers.length }}名成员
              </button>
            </div>
            <div class="grid grid-cols-4 gap-2">
              <button
                v-for="member in groupMembers.slice(0, 8)"
                :key="member.id"
                type="button"
                class="relative flex flex-col items-center gap-1 rounded-lg py-1"
                :class="member.accountId === selectedMemberId ? 'bg-primary/10' : 'hover:bg-muted'"
                @click="selectedMemberId = member.accountId"
              >
                <span
                  class="relative flex size-10 items-center justify-center rounded-full bg-primary/10 text-xs text-primary"
                  :class="member.accountId === selectedMemberId ? 'ring-2 ring-primary' : ''"
                >
                  {{ memberName(member).slice(0, 1).toUpperCase() }}
                  <span
                    v-if="imStore.isOnline(member.accountId)"
                    class="absolute bottom-0 right-0 size-2.5 rounded-full bg-green-500 ring-2 ring-card"
                  ></span>
                </span>
                <span class="w-full truncate text-center text-[11px] text-text-tertiary">
                  {{ memberName(member) }}
                </span>
                <Tag
                  v-if="isMemberOwner(member)"
                  color="gold"
                  class="!m-0 !px-1 !py-0 !text-[9px] !leading-4"
                >
                  管理员
                </Tag>
                <Tag
                  v-else-if="memberMutedNow(member)"
                  color="red"
                  class="!m-0 !px-1 !py-0 !text-[9px] !leading-4"
                >
                  已禁言
                </Tag>
              </button>
            </div>
            <div class="mt-3 grid grid-cols-4 gap-2 border-t border-border pt-3">
              <button type="button" class="flex flex-col items-center gap-1 hover:opacity-70" @click="handleInviteMember">
                <span class="flex size-10 items-center justify-center rounded-full bg-muted text-xl text-text-tertiary">+</span>
                <span class="text-[11px] text-text-tertiary">邀请</span>
              </button>
              <button
                type="button"
                :disabled="!isGroupOwner || !selectedMember || isMemberOwner(selectedMember)"
                :title="isGroupOwner ? '移除选中成员' : '仅群主可移除成员'"
                class="flex flex-col items-center gap-1 hover:opacity-70 disabled:cursor-not-allowed disabled:opacity-40"
                @click="handleRemoveSelected"
              >
                <span class="flex size-10 items-center justify-center rounded-full bg-muted text-xl text-text-tertiary">−</span>
                <span class="text-[11px] text-text-tertiary">移除</span>
              </button>
              <Dropdown
                v-if="isGroupOwner && selectedMember && !isMemberOwner(selectedMember)"
                :menu="selectedMemberMenu"
                trigger="click"
              >
                <button type="button" class="flex flex-col items-center gap-1 hover:opacity-70">
                  <span class="flex size-10 items-center justify-center rounded-full bg-muted text-sm text-text-tertiary">禁</span>
                  <span class="text-[11px] text-text-tertiary">禁言</span>
                </button>
              </Dropdown>
              <button
                v-else
                type="button"
                disabled
                class="flex cursor-not-allowed flex-col items-center gap-1 opacity-40"
              >
                <span class="flex size-10 items-center justify-center rounded-full bg-muted text-sm text-text-tertiary">禁</span>
                <span class="text-[11px] text-text-tertiary">禁言</span>
              </button>
              <button
                type="button"
                :disabled="!isGroupOwner || !selectedMember || isMemberOwner(selectedMember) || !memberMutedNow(selectedMember)"
                :title="isGroupOwner ? '解除选中成员禁言' : '仅群主可解除禁言'"
                class="flex flex-col items-center gap-1 hover:opacity-70 disabled:cursor-not-allowed disabled:opacity-40"
                @click="handleUnmuteSelected"
              >
                <span class="flex size-10 items-center justify-center rounded-full bg-muted text-sm text-text-tertiary">解</span>
                <span class="text-[11px] text-text-tertiary">解除禁言</span>
              </button>
            </div>
          </div>

          <div v-if="!isGroup" class="rounded-[10px] border border-border bg-card px-3 py-1 shadow-sm">
            <div class="flex items-center gap-2 border-b border-border py-2">
              <span class="w-[72px] shrink-0 text-xs text-text-tertiary">备注</span>
              <AInput
                v-if="remarkEditing"
                v-model:value="remarkText"
                size="small"
                :maxlength="32"
                placeholder="点击设置备注"
                @press-enter="saveRemark"
                @blur="saveRemark"
              />
              <button
                v-else
                type="button"
                class="min-w-0 flex-1 truncate rounded px-1 py-1 text-left text-sm hover:bg-muted"
                @click="startRemarkEdit"
              >
                {{ selectedConversation.remark || '点击设置备注' }}
              </button>
            </div>
            <button
              type="button"
              class="flex w-full items-center justify-between py-3 text-left text-sm hover:bg-muted"
              @click="openSearchDrawer"
            >
              <span>查找聊天记录</span>
              <span class="text-text-tertiary">›</span>
            </button>
          </div>

          <button
            type="button"
            class="w-full rounded-md py-3 text-sm font-medium text-red-500 hover:bg-muted"
            @click="handleClearMessages"
          >
            清空聊天记录
          </button>

          <button
            v-if="isGroup"
            type="button"
            :disabled="isGroupOwner"
            :title="isGroupOwner ? '群主不可退出群聊' : undefined"
            class="w-full rounded-md py-3 text-sm font-medium text-red-500 hover:bg-muted disabled:cursor-not-allowed disabled:text-text-tertiary disabled:hover:bg-transparent"
            @click="handleQuitGroup"
          >
            {{ isGroupOwner ? '群主不可退出群聊' : '退出群聊' }}
          </button>
        </aside>
      </div>
    </div>

    <Modal v-model:open="privateModalOpen" title="发起单聊" :destroy-on-close="true" @ok="startPrivateChat">
      <AccountPicker
        v-model="peerAccountIds"
        :exclude-ids="[imStore.currentAccountId]"
        :multiple="false"
        :options="accountOptions"
      />
    </Modal>
    <Modal v-model:open="groupModalOpen" title="新建群聊（上限 10 人）" @ok="createGroup">
      <AInput v-model:value="newGroupName" placeholder="群名称" />
    </Modal>
    <Modal v-model:open="memberModalOpen" title="邀请群成员（上限 10 人）" :destroy-on-close="true" @ok="addMembers">
      <AccountPicker
        v-model="inviteTargetIds"
        :exclude-ids="inviteExcludeIds"
        :options="accountOptions"
      />
    </Modal>

    <Modal v-model:open="memberManageOpen" title="群员管理" :footer="null" :width="560">
      <div class="mb-3 flex items-center justify-between">
        <span class="text-xs text-text-tertiary">共 {{ groupMembers.length }} 人，上限 10 人</span>
        <Button size="small" type="primary" @click="openInviteModal">添加成员</Button>
      </div>
      <div class="max-h-[420px] space-y-1 overflow-auto">
        <div
          v-for="member in groupMembers"
          :key="member.id"
          class="flex items-center gap-2 rounded-lg border border-border px-3 py-2"
        >
          <div
            class="flex size-8 shrink-0 items-center justify-center rounded-full bg-primary/10 text-xs text-primary"
          >
            {{ memberName(member).slice(0, 1).toUpperCase() }}
          </div>
          <div class="min-w-0 flex-1">
            <div class="truncate text-sm">{{ memberName(member) }}</div>
            <div class="flex items-center gap-1 text-[11px] text-text-tertiary">
              <span>账号 {{ member.accountId }}</span>
              <Tag v-if="isMemberOwner(member)" color="gold">群主</Tag>
              <Tag
                v-if="memberMutedNow(member)"
                color="red"
                :title="member.muteUntil ? `禁言至 ${formatDateTime(member.muteUntil)}` : undefined"
              >
                已禁言
              </Tag>
            </div>
          </div>
          <template v-if="isGroupOwner && !isMemberOwner(member)">
            <Dropdown :menu="muteMenu(member)" trigger="click">
              <Button size="small">禁言</Button>
            </Dropdown>
            <Button size="small" danger @click="handleRemoveMember(member)">移除</Button>
          </template>
        </div>
        <Empty
          v-if="!memberLoading && groupMembers.length === 0"
          description="暂无群成员"
          :image-size="40"
        />
      </div>
    </Modal>

    <Drawer
      v-model:open="searchDrawerOpen"
      title="聊天记录"
      placement="right"
      :width="700"
      :footer="null"
    >
      <div class="flex gap-2">
        <AInput
          v-model:value="searchKeyword"
          placeholder="搜索聊天记录"
          @press-enter="handleSearch"
        />
        <Button type="primary" :loading="searchLoading" @click="handleSearch">搜索</Button>
      </div>
      <div class="mt-3 flex items-center gap-1 border-b border-border pb-2">
        <button
          v-for="tab in SEARCH_TABS"
          :key="tab.value"
          type="button"
          class="rounded px-3 py-1 text-sm"
          :class="searchTab === tab.value ? 'bg-primary/10 text-primary' : 'text-text-tertiary hover:bg-muted'"
          @click="searchTab = tab.value"
        >
          {{ tab.label }}
        </button>
      </div>
      <div class="mt-3 space-y-2">
        <div
          v-for="row in filteredSearchResults"
          :key="row.id"
          class="cursor-pointer rounded-lg border border-border px-3 py-2 text-sm hover:bg-muted"
          @dblclick="locateMessage(row)"
        >
          <div class="flex items-center justify-between text-xs text-text-tertiary">
            <span>{{ row.senderName || row.senderId }}</span>
            <div class="flex items-center gap-3">
              <button type="button" class="text-primary hover:underline" @click.stop="locateMessage(row)">
                在聊天中定位
              </button>
              <span>{{ formatDateTime(row.sendTime || '') }}</span>
            </div>
          </div>
          <div class="mt-1 break-words">{{ imContentText(row) || '[消息]' }}</div>
        </div>
        <Empty
          v-if="!searchLoading && searchKeyword && filteredSearchResults.length === 0"
          :description="`未搜索到与“${searchKeyword}”相关的内容`"
          :image-size="40"
        />
      </div>
    </Drawer>

    <Modal
      v-model:open="forwardOpen"
      title="转发消息"
      :confirm-loading="forwarding"
      @ok="confirmForward"
    >
      <div class="mb-2 text-xs text-text-tertiary">
        已选择 {{ selectedMessageIds.size }} 条消息，将逐条转发到目标会话
      </div>
      <Radio.Group
        v-model:value="forwardTargetId"
        class="flex max-h-[360px] w-full flex-col gap-1 overflow-auto"
      >
        <Radio
          v-for="item in imStore.conversations"
          :key="item.id"
          :value="item.id"
          class="!mr-0 rounded-lg border border-border px-3 py-2"
        >
          <span>{{ conversationTitle(item) }}</span>
          <span class="ml-2 text-xs text-text-tertiary">
            {{ item.type === 'GROUP' ? '群聊' : '单聊' }}
          </span>
        </Radio>
      </Radio.Group>
      <Empty v-if="imStore.conversations.length === 0" description="暂无会话" :image-size="40" />
    </Modal>

    <Drawer
      v-model:open="favoriteOpen"
      title="我的收藏"
      placement="right"
      :width="520"
      :footer="null"
    >
      <div v-if="favoriteLoading" class="py-10 text-center text-sm text-text-tertiary">加载中...</div>
      <div v-else class="space-y-2">
        <div
          v-for="item in favorites"
          :key="item.id"
          class="rounded-lg border border-border px-3 py-2"
        >
          <div class="flex items-center justify-between text-xs text-text-tertiary">
            <span>{{ item.senderName || item.senderId }}</span>
            <span>{{ formatDateTime(item.sendTime || '') }}</span>
          </div>
          <div class="mt-1 break-words text-sm">
            {{ messageSummary(item as ImMessageDTO) }}
          </div>
          <div class="mt-2 flex justify-end gap-3 text-xs">
            <button type="button" class="text-primary hover:underline" @click="locateFavorite(item)">
              在聊天中定位
            </button>
            <button
              type="button"
              class="text-text-tertiary hover:underline"
              @click="handleToggleFavorite(item.messageId)"
            >
              取消收藏
            </button>
          </div>
        </div>
        <Empty v-if="favorites.length === 0" description="暂无收藏" :image-size="48" />
      </div>
    </Drawer>

    <Modal v-model:open="profileOpen" title="账号资料" :footer="null" :width="380">
      <div v-if="profileLoading" class="py-10 text-center text-sm text-text-tertiary">加载中...</div>
      <template v-else-if="profile">
        <div class="flex items-center gap-3">
          <img
            v-if="profile.avatar"
            :src="profile.avatar"
            class="size-12 shrink-0 rounded-full object-cover"
            :alt="profile.nickName || profile.accountName"
          />
          <div
            v-else
            class="flex size-12 shrink-0 items-center justify-center rounded-full bg-primary text-lg font-medium text-white"
          >
            {{ profileAvatarText }}
          </div>
          <div class="min-w-0 flex-1">
            <div class="truncate text-base font-semibold">
              {{ profile.nickName || profile.accountName || `账号 #${profile.id}` }}
            </div>
            <div class="truncate text-xs text-text-tertiary">{{ profile.accountName }}</div>
          </div>
          <Tag :color="profileOnline ? 'green' : 'default'">
            {{ profileOnline ? '在线' : '离线' }}
          </Tag>
        </div>
        <div class="mt-5 space-y-2 text-sm">
          <div class="flex justify-between">
            <span class="text-text-tertiary">账号状态</span>
            <span>{{ profile.status === 'DISABLE' ? '禁用' : '启用' }}</span>
          </div>
          <div class="flex justify-between">
            <span class="text-text-tertiary">账号ID</span>
            <span>{{ profile.id }}</span>
          </div>
          <div v-if="profile.orgId" class="flex justify-between">
            <span class="text-text-tertiary">所属组织ID</span>
            <span>{{ profile.orgId }}</span>
          </div>
        </div>
      </template>
      <Empty v-else description="暂无资料" :image-size="48" />
    </Modal>

    <Teleport to="body">
      <div
        v-if="contextMenu"
        class="fixed z-[3000] w-44 rounded-2xl bg-white py-2 shadow-[0_10px_40px_rgba(0,0,0,0.2)]"
        :style="contextMenuStyle"
        @click.stop
        @contextmenu.prevent
      >
        <div
          v-for="item in contextMenuItems"
          :key="item.key"
          role="menuitem"
          tabindex="0"
          class="cursor-pointer select-none px-4 py-2.5 text-center text-[15px] font-medium text-gray-800 hover:bg-gray-100 focus:bg-gray-100 focus:outline-none"
          :class="item.danger ? 'text-red-500 hover:bg-red-50 focus:bg-red-50' : ''"
          @click="runContextAction(item)"
        >
          {{ item.label }}
        </div>
      </div>
    </Teleport>
  </Page>
</template>
