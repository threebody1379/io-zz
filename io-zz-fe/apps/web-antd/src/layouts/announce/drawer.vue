<script setup lang="ts">
import type { AnnounceDTO } from '#/api';
import { ref, watch } from 'vue';
import { Button, Drawer, Table, Tag, message } from 'ant-design-vue';
import type { TableColumnsType } from 'ant-design-vue';

import { getAnnouncePageApi, viewAnnounceApi } from '#/api';
import { formatDateTime } from '#/utils/time';

import AnnounceDetailModal from './detail.vue';

const props = defineProps<{ open: boolean }>();
const emit = defineEmits<{
  'update:open': [boolean];
  /** 某条公告被标记为已读（供父级刷新铃铛未读） */
  read: [number];
}>();

const loading = ref(false);
const records = ref<AnnounceDTO[]>([]);
const total = ref(0);
const page = ref(1);
const pageSize = ref(10);
const readingId = ref<number>();

const columns: TableColumnsType = [
  {
    dataIndex: 'title',
    key: 'title',
    title: '标题',
    width: 200,
    ellipsis: true,
  },
  { dataIndex: 'content', key: 'content', title: '内容', ellipsis: true },
  {
    dataIndex: 'publishTime',
    key: 'publishTime',
    title: '发布时间',
    width: 170,
  },
  { dataIndex: 'viewed', key: 'viewed', title: '状态', width: 90 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 110,
  },
];

/** 去掉富文本标签，避免抽屉内渲染 HTML */
function stripHtml(html?: string): string {
  return (html ?? '').replace(/<[^>]+>/g, '').trim() || '-';
}

async function loadData() {
  loading.value = true;
  try {
    const res = await getAnnouncePageApi({
      onlyMine: true,
      page: page.value,
      pageSize: pageSize.value,
    });
    records.value = res.records ?? [];
    total.value = res.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleOpenChange(v: boolean) {
  emit('update:open', v);
}

/**
 * 打开抽屉时加载「我可见」公告
 * @description 父级把 open 置为 true 不会触发 a-drawer 的 update:open，
 * 必须监听 open prop 才会真正发起 page 请求
 */
watch(
  () => props.open,
  (v) => {
    if (v) {
      page.value = 1;
      loadData();
    }
  },
  { immediate: true },
);

/** 公告详情弹窗（与铃铛列表共用同一组件） */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 点击标题打开公告详情 */
function openDetail(row: AnnounceDTO) {
  if (row.id === undefined) {
    return;
  }
  detailId.value = row.id;
  detailOpen.value = true;
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  page.value = pagination.current ?? 1;
  pageSize.value = pagination.pageSize ?? 10;
  loadData();
}

async function markRead(row: AnnounceDTO) {
  if (row.id === undefined || row.viewed) {
    return;
  }
  readingId.value = row.id;
  try {
    await viewAnnounceApi(row.id);
    row.viewed = true;
    message.success('已标记为已读');
    emit('read', row.id);
  } catch {
    message.error('标记已读失败');
  } finally {
    readingId.value = undefined;
  }
}
</script>

<template>
  <Drawer
    :open="open"
    placement="right"
    title="我的公告"
    width="760px"
    @update:open="handleOpenChange"
  >
    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="{
        current: page,
        pageSize,
        showTotal: (t: number) => `共 ${t} 条`,
        total,
      }"
      :scroll="{ x: 700 }"
      row-key="id"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'title'">
          <Button type="link" @click="openDetail(record as AnnounceDTO)">
            {{ (record as AnnounceDTO).title || '-' }}
          </Button>
        </template>
        <template v-if="column.key === 'content'">
          <span :title="stripHtml((record as AnnounceDTO).content)">
            {{ stripHtml((record as AnnounceDTO).content) }}
          </span>
        </template>
        <template v-if="column.key === 'publishTime'">
          {{ formatDateTime((record as AnnounceDTO).publishTime) }}
        </template>
        <template v-if="column.key === 'viewed'">
          <Tag
            :color="(record as AnnounceDTO).viewed ? 'default' : 'processing'"
          >
            {{ (record as AnnounceDTO).viewed ? '已读' : '未读' }}
          </Tag>
        </template>
        <template v-if="column.key === 'operation'">
          <Button
            v-if="!(record as AnnounceDTO).viewed"
            :loading="readingId === (record as AnnounceDTO).id"
            size="small"
            type="link"
            @click="markRead(record as AnnounceDTO)"
          >
            标记已读
          </Button>
          <span v-else class="text-muted-foreground">—</span>
        </template>
      </template>
    </Table>

    <!-- 公告详情弹窗（共用组件） -->
    <AnnounceDetailModal v-model:open="detailOpen" :id="detailId" />
  </Drawer>
</template>
