<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  DtsTaskDTO,
  DtsTaskPageQuery,
  DtsTaskStatus,
  DtsTaskType,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Form, Input, message, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  DTS_TASK_STATUS_OPTIONS,
  DTS_TASK_TYPE_OPTIONS,
  dtsTaskStatusColor,
  dtsTaskStatusText,
  dtsTaskTypeText,
  getDtsTaskPageApi,
  getOssUrlsApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const queryForm = reactive<{
  nameLike?: string;
  status?: DtsTaskStatus;
  type?: DtsTaskType;
}>({
  nameLike: undefined,
  status: undefined,
  type: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<DtsTaskDTO[]>([]);
const total = ref(0);

/** 下载中任务 ID */
const downloadingId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: 'ID', width: 90 },
  { dataIndex: 'filename', key: 'filename', title: '文件名', minWidth: 200, ellipsis: true },
  { dataIndex: 'type', key: 'type', title: '类型', width: 90 },
  { dataIndex: 'scene', key: 'scene', title: '业务场景', width: 140, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'rowCount', key: 'rowCount', title: '数据行数', width: 100 },
  { dataIndex: 'endTime', key: 'endTime', title: '结束时间', width: 180 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, status, type } = queryForm;
    const params: DtsTaskPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    // infra-server 空字符串会触发参数校验失败，仅传有值字段
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (status) {
      params.status = status;
    }
    if (type) {
      params.type = type;
    }
    const pageData = await getDtsTaskPageApi(params);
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
  queryForm.nameLike = undefined;
  queryForm.status = undefined;
  queryForm.type = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 是否可下载：仅 SUCCESS 且存在 url 时可下载 */
function canDownload(row: DtsTaskDTO) {
  return row.status === 'SUCCESS' && !!row.url?.trim();
}

/**
 * 下载文件：先经 /oss/get-urls 将 url 换为可访问地址（PRIVATE 桶生成临时签名），
 * 解析失败则回退原始 url；再通过隐藏 iframe 直接触发浏览器下载（不弹窗、不离开当前页面）
 */
async function handleDownload(row: DtsTaskDTO) {
  if (!canDownload(row)) {
    message.warning('该任务尚未生成文件，暂不可下载');
    return;
  }
  const rawUrl = (row.url ?? '').trim();
  downloadingId.value = row.id;
  try {
    let accessibleUrl = rawUrl;
    try {
      const urlMap = await getOssUrlsApi([rawUrl]);
      accessibleUrl = urlMap[rawUrl] ?? rawUrl;
    } catch {
      // 换取失败（如 url 非 OSS 地址）回退原始地址，仍可尝试直接下载
      accessibleUrl = rawUrl;
    }
    triggerDownload(accessibleUrl, row.filename?.trim());
    message.success('已开始下载');
  } catch (error) {
    console.error('[dts-task] 下载失败:', error);
    message.error('下载失败，请稍后重试');
  } finally {
    downloadingId.value = undefined;
  }
}

/**
 * 触发浏览器下载：创建 a 标签并点击（不受弹窗拦截、也不依赖异步后的用户手势上下文）。
 * - 同域地址：download 属性直接触发下载并保留文件名
 * - 跨域 OSS 地址：download 被忽略，target=_blank 在新标签页打开，
 *   服务端返回 Content-Disposition: attachment 时浏览器直接下载，否则预览
 * 相比隐藏 iframe 更可靠，且在跨域场景下能给出可见的浏览器反应。
 */
function triggerDownload(targetUrl: string, fileName?: string): void {
  const a = document.createElement('a');
  a.href = targetUrl;
  a.rel = 'noopener';
  a.target = '_blank';
  if (fileName) {
    a.download = fileName;
  }
  document.body.append(a);
  a.click();
  a.remove();
}

onMounted(() => {
  loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="文件名" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-48"
            placeholder="请输入文件名"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-32"
            placeholder="任务类型"
            :options="DTS_TASK_TYPE_OPTIONS"
            @change="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
            placeholder="任务状态"
            :options="DTS_TASK_STATUS_OPTIONS"
            @change="handleSearch"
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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'filename'">
            <span :title="(record as DtsTaskDTO).filename || '-'">
              {{ (record as DtsTaskDTO).filename || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'type'">
            <Tag>{{ dtsTaskTypeText((record as DtsTaskDTO).type) }}</Tag>
          </template>
          <template v-if="column.key === 'scene'">
            <span :title="(record as DtsTaskDTO).scene || '-'">
              {{ (record as DtsTaskDTO).scene || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <div class="flex flex-col gap-1">
              <Tag :color="dtsTaskStatusColor((record as DtsTaskDTO).status)">
                {{ dtsTaskStatusText((record as DtsTaskDTO).status) }}
              </Tag>
              <span
                v-if="(record as DtsTaskDTO).status === 'FAIL' && (record as DtsTaskDTO).failMsg"
                class="text-xs text-destructive"
                :title="(record as DtsTaskDTO).failMsg"
              >
                {{ (record as DtsTaskDTO).failMsg }}
              </span>
            </div>
          </template>
          <template v-if="column.key === 'rowCount'">
            {{ (record as DtsTaskDTO).rowCount ?? '-' }}
          </template>
          <template v-if="column.key === 'endTime'">
            {{ formatDateTime((record as DtsTaskDTO).endTime) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as DtsTaskDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button
              size="small"
              type="link"
              :disabled="!canDownload(record as DtsTaskDTO)"
              :loading="downloadingId === (record as DtsTaskDTO).id"
              @click="handleDownload(record as DtsTaskDTO)"
            >
              下载
            </Button>
          </template>
        </template>
      </Table>
    </Card>
  </Page>
</template>
