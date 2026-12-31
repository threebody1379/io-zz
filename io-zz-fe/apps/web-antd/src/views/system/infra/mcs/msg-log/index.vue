<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { McsMsgLog, McsMsgLogStatus, WebOption } from '#/api';

import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import { Button, Spin, Table, Tag } from 'ant-design-vue';

import {
  getMcsMsgLogListApi,
  getMcsMsgLogStatusOptions,
  getMcsPushTypeOptions,
} from '#/api';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 嵌入模式：隐藏返回按钮等页面级 UI */
  embedded?: boolean;
  /** 所属消息 ID（嵌入模式由父组件传入；独立页面模式从路由 query 读取） */
  mcsMsgId?: number;
  /** 消息标题（可选，用于展示） */
  msgTitle?: string;
}>();

const route = useRoute();
const router = useRouter();

/** 实际使用的消息 ID：prop 优先，其次路由 query */
const effectiveMsgId = computed<number | undefined>(() => {
  if (props.mcsMsgId !== undefined) {
    return props.mcsMsgId;
  }
  const raw = route.query.mcsMsgId;
  if (typeof raw === 'string') {
    const n = Number(raw);
    return Number.isFinite(n) && n > 0 ? n : undefined;
  }
  return undefined;
});

/** 实际使用的消息标题 */
const effectiveMsgTitle = computed<string>(() => {
  if (props.msgTitle !== undefined) {
    return props.msgTitle;
  }
  const raw = route.query.msgTitle;
  return typeof raw === 'string' ? raw : '';
});

const pushTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const loading = ref(false);
const records = ref<McsMsgLog[]>([]);

const pushTypeMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of pushTypeOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

const statusMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of statusOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

function pushTypeText(type?: string) {
  if (!type) {
    return '-';
  }
  return pushTypeMap.value[type] ?? type;
}

function statusText(status?: McsMsgLogStatus) {
  if (!status) {
    return '-';
  }
  return statusMap.value[status] ?? status;
}

function logStatusColor(status?: McsMsgLogStatus) {
  switch (status) {
    case 'CONFIRMED': {
      return 'success';
    }
    case 'FAILED': {
      return 'error';
    }
    case 'PUSHED': {
      return 'processing';
    }
    default: {
      return 'default';
    }
  }
}

const columns: TableColumnsType = [
  { dataIndex: 'pushType', key: 'pushType', title: '渠道', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 120 },
  { dataIndex: 'pushTime', key: 'pushTime', title: '推送时间', width: 180 },
  { dataIndex: 'confirmTime', key: 'confirmTime', title: '确认时间', width: 180 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
];

async function loadData() {
  if (effectiveMsgId.value === undefined) {
    records.value = [];
    return;
  }
  loading.value = true;
  try {
    records.value =
      (await getMcsMsgLogListApi({ mcsMsgId: effectiveMsgId.value })) ?? [];
  } catch {
    records.value = [];
  } finally {
    loading.value = false;
  }
}

function handleBack() {
  router.push({ path: '/system/infra/mcs/msg' });
}

/** 嵌入模式下 mcsMsgId 变化时重新加载 */
watch(
  () => props.mcsMsgId,
  () => {
    if (props.embedded) {
      loadData();
    }
  },
)

onMounted(() => {
  if (!props.embedded) {
    getMcsPushTypeOptions().then((options) => {
      pushTypeOptions.value = options;
    });
  }
  getMcsMsgLogStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMcsPushTypeOptions().then((options) => {
    pushTypeOptions.value = options;
  });
  loadData();
});
</script>

<template>
  <Page v-if="!embedded">
    <TableCard>
      <template #actions>
        <Button @click="handleBack">返回消息列表</Button>
      </template>
      <template #extra>
        <span v-if="effectiveMsgId" class="text-sm text-muted-foreground">
          推送记录 · 消息 #{{ effectiveMsgId }}
        </span>
        <span v-if="effectiveMsgTitle" class="text-sm text-muted-foreground">
          · {{ effectiveMsgTitle }}
        </span>
      </template>

      <Spin :spinning="loading">
        <Table
          v-if="effectiveMsgId !== undefined"
          :columns="columns"
          :data-source="records"
          :pagination="false"
          :scroll="{ y: 500 }"
          row-key="id"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'pushType'">
              <Tag color="blue">{{ pushTypeText((record as McsMsgLog).pushType) }}</Tag>
            </template>
            <template v-if="column.key === 'status'">
              <Tag :color="logStatusColor((record as McsMsgLog).status)">
                {{ statusText((record as McsMsgLog).status) }}
              </Tag>
            </template>
            <template v-if="column.key === 'pushTime'">
              {{ formatDateTime((record as McsMsgLog).pushTime) }}
            </template>
            <template v-if="column.key === 'confirmTime'">
              {{ formatDateTime((record as McsMsgLog).confirmTime) }}
            </template>
            <template v-if="column.key === 'createTime'">
              {{ formatDateTime((record as McsMsgLog).createTime) }}
            </template>
          </template>
        </Table>

        <div
          v-else
          class="flex flex-col items-center justify-center py-12 text-center"
        >
          <p class="text-base text-muted-foreground">缺少消息 ID 参数</p>
          <p class="mt-1 text-sm text-muted-foreground">
            请从消息记录列表点击「推送记录」进入本页面
          </p>
          <Button class="mt-4" type="primary" @click="handleBack">
            返回消息列表
          </Button>
        </div>
      </Spin>
    </TableCard>
  </Page>

  <!-- 嵌入模式：仅渲染表格 -->
  <TableCard v-else>
    <div v-if="effectiveMsgTitle" class="mb-3 text-sm text-muted-foreground">
      消息标题：{{ effectiveMsgTitle }}
    </div>
    <Spin :spinning="loading">
      <Table
        :columns="columns"
        :data-source="records"
        :pagination="false"
        :scroll="{ y: 400 }"
        row-key="id"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'pushType'">
            <Tag color="blue">{{ pushTypeText((record as McsMsgLog).pushType) }}</Tag>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="logStatusColor((record as McsMsgLog).status)">
              {{ statusText((record as McsMsgLog).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'pushTime'">
            {{ formatDateTime((record as McsMsgLog).pushTime) }}
          </template>
          <template v-if="column.key === 'confirmTime'">
            {{ formatDateTime((record as McsMsgLog).confirmTime) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as McsMsgLog).createTime) }}
          </template>
        </template>
      </Table>
    </Spin>
  </TableCard>
</template>
