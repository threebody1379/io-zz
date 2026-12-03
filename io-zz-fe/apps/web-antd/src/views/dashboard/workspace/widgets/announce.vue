<script lang="ts" setup>
import type { AnnounceDTO } from '#/api';

import { onMounted, onUnmounted, ref } from 'vue';

import { AnalysisChartCard } from '@vben/common-ui';

import { Badge, Button, Spin } from 'ant-design-vue';

import {
  getAnnounceListApi,
  subscribeAnnounceUpdates,
  viewAnnounceApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import AnnounceDetailModal from '#/layouts/announce/detail.vue';
import AnnounceDrawer from '#/layouts/announce/drawer.vue';

/** 去掉富文本标签，卡片内不渲染 HTML */
function stripHtml(html?: string): string {
  return (html ?? '').replace(/<[^>]+>/g, '').trim();
}

const loading = ref(false);
/** 仅我可见 + 未读公告 */
const unreadList = ref<AnnounceDTO[]>([]);
const readingId = ref<number>();
const drawerOpen = ref(false);
const detailOpen = ref(false);
const detailId = ref<number>();
let stopAnnounceStream: (() => void) | undefined;

async function loadUnread(silent = false) {
  if (!silent) {
    loading.value = true;
  }
  try {
    const list = await getAnnounceListApi({
      onlyMine: true,
      onlyUnviewed: true,
    });
    unreadList.value = (list ?? []).slice(0, 5);
  } catch {
    // 拉取失败静默，保留上一次数据
  } finally {
    if (!silent) {
      loading.value = false;
    }
  }
}

/** 标记单条已读：调用接口后从未读列表移除 */
async function markRead(row: AnnounceDTO) {
  if (row.id === undefined) {
    return;
  }
  readingId.value = row.id;
  try {
    await viewAnnounceApi(row.id);
  } catch {
    // 忽略单条失败
  } finally {
    readingId.value = undefined;
  }
  unreadList.value = unreadList.value.filter((item) => item.id !== row.id);
}

/** 点击标题查看详情 */
function openDetail(row: AnnounceDTO) {
  if (row.id === undefined) {
    return;
  }
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 抽屉内标记已读后，同步从本地未读列表移除 */
function handleDrawerRead(id: number) {
  unreadList.value = unreadList.value.filter((item) => item.id !== id);
}

onMounted(() => {
  loadUnread();
  stopAnnounceStream = subscribeAnnounceUpdates(() => {
    void loadUnread(true);
  });
});

onUnmounted(() => {
  stopAnnounceStream?.();
});
</script>

<template>
  <AnalysisChartCard class="mt-5" title="系统公告">
    <Spin :spinning="loading">
      <ul v-if="unreadList.length" class="divide-y divide-border" role="list">
        <li
          v-for="item in unreadList"
          :key="item.id"
          class="flex items-start justify-between gap-x-3 py-3.5"
        >
          <div class="min-w-0 flex-1">
            <button
              type="button"
              class="flex w-full min-w-0 cursor-pointer items-center gap-1.5 text-left"
              :title="item.title"
              @click="openDetail(item)"
            >
              <Badge status="error" class="shrink-0" />
              <span
                class="truncate text-sm/5 font-medium text-foreground hover:underline"
              >
                {{ item.title || '-' }}
              </span>
            </button>
            <p
              v-if="item.content"
              class="mt-0.5 truncate text-xs/5 text-muted-foreground"
              :title="stripHtml(item.content)"
            >
              {{ stripHtml(item.content) }}
            </p>
          </div>
          <div class="flex shrink-0 flex-col items-end gap-1">
            <span class="text-xs/5 text-muted-foreground/80">
              {{ formatDateTime(item.publishTime ?? item.createTime) }}
            </span>
            <Button
              :loading="readingId === item.id"
              size="small"
              type="link"
              @click="markRead(item)"
            >
              标为已读
            </Button>
          </div>
        </li>
      </ul>
      <div
        v-else-if="!loading"
        class="flex flex-col items-center justify-center py-8 text-center"
      >
        <p class="text-sm text-muted-foreground">暂无未读公告</p>
      </div>
    </Spin>
    <div class="mt-2 border-t border-dashed border-border pt-2 text-right">
      <Button size="small" type="link" @click="drawerOpen = true">
        查看全部公告
      </Button>
    </div>
  </AnalysisChartCard>

  <AnnounceDrawer v-model:open="drawerOpen" @read="handleDrawerRead" />
  <AnnounceDetailModal v-model:open="detailOpen" :id="detailId" />
</template>
