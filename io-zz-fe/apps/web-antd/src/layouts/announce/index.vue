<script lang="ts" setup>
import type { NotificationItem } from '@vben/layouts';

import { computed, onMounted, onUnmounted, ref } from 'vue';

import { Notification } from '@vben/layouts';

import type { AnnounceDTO } from '#/api';
import {
  getAnnounceListApi,
  subscribeAnnounceUpdates,
  viewAnnounceApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import AnnounceDetailModal from './detail.vue';
import AnnounceDrawer from './drawer.vue';

/** 系统公告默认头像（公告无头像字段，用内置 SVG 避免破图） */
const SYSTEM_AVATAR =
  'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" width="40" height="40"><rect width="40" height="40" rx="20" fill="%234285f4"/><text x="20" y="27" font-size="20" text-anchor="middle" fill="white">📢</text></svg>';

/** 去掉富文本标签 */
function stripHtml(html?: string): string {
  return (html ?? '').replace(/<[^>]+>/g, '').trim();
}

/** 公告 DTO → 铃铛通知项 */
function toNotificationItem(dto: AnnounceDTO): NotificationItem {
  return {
    avatar: SYSTEM_AVATAR,
    date: formatDateTime(dto.publishTime ?? dto.createTime),
    id: dto.id as number,
    isRead: dto.viewed === true,
    message: stripHtml(dto.content).slice(0, 60) || '-',
    title: dto.title ?? '-',
  };
}

const notifications = ref<NotificationItem[]>([]);
const drawerOpen = ref(false);
const detailOpen = ref(false);
const detailId = ref<number>();
let stopAnnounceStream: (() => void) | undefined;

const showDot = computed(() =>
  notifications.value.some((item) => !item.isRead),
);

/** 拉取「仅我可见 + 未读」公告，作为铃铛列表 */
async function loadUnread() {
  try {
    const list = await getAnnounceListApi({
      onlyMine: true,
      onlyUnviewed: true,
    });
    notifications.value = (list ?? []).map(toNotificationItem);
  } catch {
    // 拉取失败静默，保留上一次数据
  }
}

function removeFromList(id: number) {
  notifications.value = notifications.value.filter((item) => item.id !== id);
}

/** 单条标记已读（铃铛内对勾） */
async function handleRead(item: NotificationItem) {
  const id = Number(item.id);
  if (!id) {
    return;
  }
  try {
    await viewAnnounceApi(id);
  } catch {
    // 忽略单条失败
  }
  removeFromList(id);
}

/** 单条删除（铃铛内 X）：视为已读后从列表移除 */
async function handleRemove(item: NotificationItem) {
  await handleRead(item);
}

/** 全部已读（铃铛内邮件勾）：批量标记后清空列表 */
async function handleMakeAll() {
  const ids = notifications.value
    .filter((item) => !item.isRead)
    .map((item) => Number(item.id))
    .filter(Boolean);
  await Promise.all(ids.map((id) => viewAnnounceApi(id).catch(() => {})));
  notifications.value = [];
}

/** 清空（铃铛内清空按钮）：等同全部已读 */
function handleClear() {
  handleMakeAll();
}

/** 查看全部：打开抽屉 */
function viewAll() {
  drawerOpen.value = true;
}

/** 点击铃铛列表某条公告：弹出公告详情 */
function handleClick(item: NotificationItem) {
  const id = Number(item.id);
  if (!id) {
    return;
  }
  detailId.value = id;
  detailOpen.value = true;
}

/** 抽屉内单条已读后，同步从铃铛未读列表移除 */
function handleDrawerRead(id: number) {
  removeFromList(id);
}

onMounted(() => {
  loadUnread();
  stopAnnounceStream = subscribeAnnounceUpdates(() => {
    void loadUnread();
  });
});

onUnmounted(() => {
  stopAnnounceStream?.();
});
</script>

<template>
  <Notification
    :dot="showDot"
    :notifications="notifications"
    @clear="handleClear"
    @read="handleRead"
    @remove="handleRemove"
    @make-all="handleMakeAll"
    @on-click="handleClick"
    @view-all="viewAll"
  />
  <AnnounceDrawer v-model:open="drawerOpen" @read="handleDrawerRead" />
  <AnnounceDetailModal v-model:open="detailOpen" :id="detailId" />
</template>
