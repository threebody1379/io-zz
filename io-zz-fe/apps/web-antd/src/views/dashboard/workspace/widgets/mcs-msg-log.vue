<script lang="ts" setup>
import type { McsMsgDTO, McsMsgLog } from '#/api';

import { computed, onMounted, onUnmounted, ref } from 'vue';

import { AnalysisChartCard } from '@vben/common-ui';

import { Badge, Button, Drawer, message, Space } from 'ant-design-vue';
import dayjs from 'dayjs';

import {
  getMcsMsgDetailApi,
  getMcsMsgLogListApi,
  upsertMcsMsgLogApi,
} from '#/api';
import { DATE_TIME_FORMAT_ISO } from '#/utils/time';
import McsMsgDetail from '#/views/system/infra/mcs/msg/detail.vue';

const loading = ref(false);
/** 当前用户未读站内信日志（后端 onlyMine + onlyUnviewed 过滤） */
const unreadLogs = ref<McsMsgLog[]>([]);
/** mcsMsgId -> McsMsgDTO 映射（批量拉取消息详情用于展示标题/正文） */
const msgCache = ref<Record<number, McsMsgDTO>>({});
/** 正在标记已读的日志 ID */
const readingLogId = ref<number>();

/** 详情抽屉 */
const detailOpen = ref(false);
const detailMsgId = ref<number>();

let pollTimer: ReturnType<typeof setInterval> | undefined;

/** 展示用的未读消息列表（INBOX 日志按 mcsMsgId 去重，取最新一条） */
const unreadItems = computed<McsMsgLog[]>(() => {
  const inboxLogs = unreadLogs.value.filter((l) => l.pushType === 'INBOX');
  const map = new Map<number, McsMsgLog>();
  for (const log of inboxLogs) {
    const msgId = log.mcsMsgId;
    if (msgId === undefined) {
      continue;
    }
    const existing = map.get(msgId);
    if (!existing || dayjs(log.createTime).valueOf() > dayjs(existing.createTime).valueOf()) {
      map.set(msgId, log);
    }
  }
  return [...map.values()].sort(
    (a, b) => dayjs(b.createTime).valueOf() - dayjs(a.createTime).valueOf(),
  );
});

/** 从缓存获取消息标题 */
function msgTitle(log: McsMsgLog): string {
  if (log.mcsMsgId === undefined) {
    return '';
  }
  return msgCache.value[log.mcsMsgId]?.title ?? '';
}

/** 从缓存获取消息正文 */
function msgContent(log: McsMsgLog): string {
  if (log.mcsMsgId === undefined) {
    return '';
  }
  return msgCache.value[log.mcsMsgId]?.content ?? '';
}

async function loadUnread() {
  loading.value = true;
  try {
    unreadLogs.value =
      (await getMcsMsgLogListApi({
        onlyMine: true,
        onlyUnviewed: true,
        pushType: 'INBOX',
      })) ?? [];

    // 批量预拉取前 10 条消息详情（展示标题/正文）
    const topIds = unreadLogs.value
      .filter((l) => l.mcsMsgId !== undefined)
      .map((l) => l.mcsMsgId as number)
      .filter((id, i, arr) => arr.indexOf(id) === i)
      .slice(0, 10);
    await Promise.all(
      topIds
        .filter((id) => !msgCache.value[id])
        .map(async (id) => {
          try {
            msgCache.value[id] = await getMcsMsgDetailApi(id);
          } catch {
            // 单条失败不影响整体
          }
        }),
    );
  } catch {
    // 拉取失败静默，保留上一次数据
  } finally {
    loading.value = false;
  }
}

/** 标记单条已读：修改 INBOX 渠道日志为 CONFIRMED */
async function markRead(log?: McsMsgLog) {
  if (log?.id === undefined) {
    return;
  }
  readingLogId.value = log.id;
  try {
    await upsertMcsMsgLogApi({
      id: log.id,
      status: 'CONFIRMED',
      confirmTime: dayjs().format(DATE_TIME_FORMAT_ISO),
    });
    message.success('已标记为已读');
  } catch {
    message.error('标记已读失败');
    return;
  } finally {
    readingLogId.value = undefined;
  }
  unreadLogs.value = unreadLogs.value.filter((l) => l.id !== log.id);
}

/** 查看消息详情（点击标题） */
function openDetail(log: McsMsgLog) {
  if (log.mcsMsgId === undefined) {
    return;
  }
  detailMsgId.value = log.mcsMsgId;
  detailOpen.value = true;
}

/** 详情抽屉内标记已读后，同步从未读列表移除 */
function handleDetailMarkRead() {
  const log = unreadLogs.value.find((l) => l.mcsMsgId === detailMsgId.value);
  if (log) {
    markRead(log);
  }
}

/** 60 秒轮询刷新未读 */
onMounted(() => {
  loadUnread();
  pollTimer = setInterval(loadUnread, 60_000);
});

onUnmounted(() => {
  if (pollTimer) {
    clearInterval(pollTimer);
  }
});
</script>

<template>
  <AnalysisChartCard class="mt-5" title="我的消息">
    <div v-if="loading && !unreadItems.length" class="py-8 text-center">
      <span class="text-sm text-muted-foreground">加载中...</span>
    </div>
    <ul v-else-if="unreadItems.length" class="divide-y divide-border" role="list">
      <li
        v-for="log in unreadItems"
        :key="log.id"
        class="flex items-start justify-between gap-x-3 py-3.5"
      >
        <div class="min-w-0 flex-1">
          <button
            type="button"
            class="flex w-full min-w-0 cursor-pointer items-center gap-1.5 text-left"
            :title="msgTitle(log) || '消息详情'"
            @click="openDetail(log)"
          >
            <Badge status="error" class="shrink-0" />
            <span class="truncate text-sm/5 font-medium text-foreground hover:underline">
              {{ msgTitle(log) || `消息 #${log.mcsMsgId}` }}
            </span>
          </button>
          <p
            v-if="msgContent(log)"
            class="mt-0.5 truncate text-xs/5 text-muted-foreground"
            :title="msgContent(log)"
          >
            {{ msgContent(log) }}
          </p>
        </div>
        <div class="flex shrink-0 flex-col items-end gap-1">
          <Button
            :loading="readingLogId === log.id"
            size="small"
            type="link"
            @click="markRead(log)"
          >
            标为已读
          </Button>
        </div>
      </li>
    </ul>
    <div
      v-else
      class="flex flex-col items-center justify-center py-8 text-center"
    >
      <p class="text-sm text-muted-foreground">暂无未读消息</p>
    </div>
  </AnalysisChartCard>

  <!-- 消息详情抽屉 -->
  <Drawer
    v-model:open="detailOpen"
    placement="right"
    title="消息详情"
    width="720px"
  >
    <McsMsgDetail :id="detailMsgId" />
    <template #footer>
      <Space>
        <Button @click="detailOpen = false">关闭</Button>
        <Button
          v-if="unreadLogs.some((l) => l.mcsMsgId === detailMsgId && l.pushType === 'INBOX')"
          type="primary"
          @click="handleDetailMarkRead"
        >
          标记已读
        </Button>
      </Space>
    </template>
  </Drawer>
</template>
