<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { ShortUrlDTO, ShortUrlPageQuery, WebOption } from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Input,
  message,
  Select,
  Space,
  Table,
} from 'ant-design-vue';

import {
  getShortUrlApi,
  getShortUrlPageApi,
  getShortUrlRuleOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import ShortUrlDetail from './detail.vue';

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<ShortUrlDTO[]>([]);
const total = ref(0);

const ruleOptions = ref<WebOption[]>([]);

const queryForm = reactive<{
  path?: string;
  ruleCode?: string;
  shortCode?: string;
}>({
  ruleCode: undefined,
  path: undefined,
  shortCode: undefined,
});

// 生成短链
const genForm = reactive<{
  path: string;
  ruleCode?: string;
}>({
  ruleCode: undefined,
  path: '',
});
const genLoading = ref(false);
const genResult = ref<{ closeTime?: string; shortUrl?: string } | null>(null);

const detailOpen = ref(false);
const detailId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'ruleCode', key: 'ruleCode', title: '规则编码', width: 180 },
  { dataIndex: 'shortCode', key: 'shortCode', title: '短码', width: 180 },
  { dataIndex: 'path', key: 'path', title: '原始路径', width: 320, ellipsis: true },
  { dataIndex: 'accessCount', key: 'accessCount', title: '访问次数', width: 110 },
  { dataIndex: 'openTime', key: 'openTime', title: '开启时间', width: 180 },
  { dataIndex: 'closeTime', key: 'closeTime', title: '关闭/过期时间', width: 180 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 100 },
];

const ruleMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of ruleOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

function ruleText(code?: string) {
  if (!code) {
    return '-';
  }
  return ruleMap.value[code] ?? code;
}

async function loadData() {
  loading.value = true;
  try {
    const { ruleCode, path, shortCode } = queryForm;
    const params: ShortUrlPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (ruleCode) {
      params.ruleCode = ruleCode;
    }
    if (path) {
      params.path = path;
    }
    if (shortCode) {
      params.shortCode = shortCode;
    }
    const pageData = await getShortUrlPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
}

function handleReset() {
  queryForm.ruleCode = undefined;
  queryForm.path = undefined;
  queryForm.shortCode = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: ShortUrlDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

async function handleGenerate() {
  const ruleCode = genForm.ruleCode;
  const path = genForm.path.trim();
  if (!ruleCode) {
    message.warning('请选择规则');
    return;
  }
  if (!path) {
    message.warning('请输入原始路径');
    return;
  }
  genLoading.value = true;
  try {
    const resp = await getShortUrlApi({ ruleCode, path });
    genResult.value = { shortUrl: resp.shortUrl, closeTime: resp.closeTime };
    message.success('短链生成成功');
    handleSearch();
  } finally {
    genLoading.value = false;
  }
}

async function copyShortUrl() {
  const url = genResult.value?.shortUrl;
  if (!url) {
    return;
  }
  try {
    await navigator.clipboard.writeText(url);
    message.success('已复制短链地址');
  } catch {
    message.warning('复制失败，请手动选择复制');
  }
}

onMounted(() => {
  loadData();
  getShortUrlRuleOptions().then((options) => {
    ruleOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card class="mb-4">
      <template #title>
        <span class="flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          生成短链
        </span>
      </template>
      <Form class="flex flex-wrap items-end gap-3" layout="inline" :model="genForm">
        <Form.Item label="规则" name="ruleCode">
          <Select
            v-model:value="genForm.ruleCode"
            allow-clear
            class="w-56"
            placeholder="请选择短链规则"
            :options="ruleOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="原始路径" name="path">
          <Input
            v-model:value="genForm.path"
            allow-clear
            class="w-96"
            placeholder="如 /api/order/detail?id=123"
            @press-enter="handleGenerate"
          />
        </Form.Item>
        <Form.Item>
          <Button :loading="genLoading" type="primary" @click="handleGenerate">生成</Button>
        </Form.Item>
      </Form>
      <div v-if="genResult?.shortUrl" class="mt-3 flex items-center gap-2">
        <span class="text-xs text-muted-foreground">短链地址：</span>
        <a :href="genResult.shortUrl" class="break-all text-sm text-primary" target="_blank">
          {{ genResult.shortUrl }}
        </a>
        <Button size="small" type="link" @click="copyShortUrl">复制</Button>
        <span class="text-xs text-muted-foreground">
          （过期时间：{{ formatDateTime(genResult.closeTime) }}）
        </span>
      </div>
    </Card>

    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="规则" name="ruleCode">
          <Select
            v-model:value="queryForm.ruleCode"
            allow-clear
            class="w-56"
            placeholder="请选择规则"
            :options="ruleOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="原始路径" name="path">
          <Input
            v-model:value="queryForm.path"
            allow-clear
            class="w-72"
            placeholder="原始路径模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="短码" name="shortCode">
          <Input
            v-model:value="queryForm.shortCode"
            allow-clear
            class="w-48"
            placeholder="短码精确匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 数据表格 -->
      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        :scroll="{ x: 1500 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'ruleCode'">
            {{ ruleText((record as ShortUrlDTO).ruleCode) }}
          </template>
          <template v-if="column.key === 'openTime'">
            {{ formatDateTime((record as ShortUrlDTO).openTime) }}
          </template>
          <template v-if="column.key === 'closeTime'">
            {{ formatDateTime((record as ShortUrlDTO).closeTime) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as ShortUrlDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as ShortUrlDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="短链详情"
      width="720px"
    >
      <ShortUrlDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
