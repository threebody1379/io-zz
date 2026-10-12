<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  OssFileDTO,
  OssFilePageQuery,
  OssFileType,
  OssProviderBucketDTO,
  OssProviderDTO,
  WebOption,
} from '#/api';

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
  Tag,
} from 'ant-design-vue';

import {
  getOssBucketPageApi,
  getOssFilePageApi,
  getOssFileTypeOptions,
  getOssProviderListApi,
  getOssProviderTypeOptions,
  getOssUrlsApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import OssFileDetail from './detail.vue';
import OssFileUpload from './upload.vue';

/** 查询表单 */
const queryForm = reactive<{
  bizNo?: string;
  bizType?: string;
  bucketId?: number;
  fileType?: OssFileType;
  nameLike?: string;
  providerId?: number;
}>({
  nameLike: undefined,
  fileType: undefined,
  providerId: undefined,
  bucketId: undefined,
  bizType: undefined,
  bizNo: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<OssFileDTO[]>([]);
const total = ref(0);

/** 服务商/桶下拉与名称映射 */
const providerOptions = ref<OssProviderDTO[]>([]);
/** 服务商类型下拉选项（用于把 type 渲染为展示文本） */
const providerTypeOptions = ref<WebOption[]>([]);

/** 服务商 ID → 展示文本（provider 无 name 字段，按 type 的 desc 展示） */
function providerLabel(providerId?: number) {
  const provider = providerOptions.value.find((item) => item.id === providerId);
  if (!provider?.type) {
    return providerId ? `#${providerId}` : '-';
  }
  const desc =
    providerTypeOptions.value.find((item) => item.code === provider.type)?.name ??
    provider.type;
  return `${desc}（#${providerId}）`;
}
const buckets = ref<OssProviderBucketDTO[]>([]);
/** 文件分类下拉选项 */
const fileTypeOptions = ref<WebOption[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 上传文件抽屉 ---------- */
const uploadOpen = ref(false);

/** ---------- 下载中状态 ---------- */
const downloadingId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: 'ID', width: 80 },
  { dataIndex: 'name', key: 'name', title: '文件名', minWidth: 180, ellipsis: true },
  { dataIndex: 'fileType', key: 'fileType', title: '分类', width: 100 },
  { dataIndex: 'size', key: 'size', title: '大小', width: 110 },
  { dataIndex: 'providerId', key: 'providerId', title: '所属服务商', width: 140 },
  { dataIndex: 'bucketId', key: 'bucketId', title: '所属桶', width: 130 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 150 },
  { dataIndex: 'uploadTime', key: 'uploadTime', title: '上传时间', width: 180 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 文件分类 → 文本 */
function fileTypeText(fileType?: OssFileType) {
  return fileTypeOptions.value.find((item) => item.code === fileType)?.name ?? fileType ?? '-';
}

/** 服务商 ID → 名称 */
function providerName(providerId?: number) {
  return providerLabel(providerId);
}

/** 桶 ID → 别名 */
function bucketAlias(bucketId?: number) {
  return (
    buckets.value.find((item) => item.id === bucketId)?.alias ??
    (bucketId ? `桶 #${bucketId}` : '-')
  );
}

/** 桶下拉：按当前选中的服务商过滤 */
const bucketOptions = computed(() =>
  buckets.value
    .filter(
      (item) =>
        !queryForm.providerId ||
        queryForm.bucketId === item.id ||
        item.providerId === queryForm.providerId,
    )
    .map((item) => ({ label: item.alias ?? item.name ?? '', value: item.id })),
);

/** 文件大小（字节） → 人类可读 */
function fileSizeText(size = 0) {
  if (size <= 0) {
    return '-';
  }
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let index = 0;
  let result = size;
  while (result >= 1024 && index < units.length - 1) {
    result /= 1024;
    index += 1;
  }
  return `${result >= 100 || index === 0 ? Math.round(result) : result.toFixed(2)} ${units[index]}`;
}

/** 加载文件列表 */
async function loadData() {
  loading.value = true;
  try {
    const { bizNo, bizType, bucketId, fileType, nameLike, providerId } = queryForm;
    // infra-server 空字符串会触发参数校验失败，仅传有值字段
    const params: OssFilePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (fileType) {
      params.fileType = fileType;
    }
    if (providerId) {
      params.providerId = providerId;
    }
    if (bucketId) {
      params.bucketId = bucketId;
    }
    if (bizType) {
      params.bizType = bizType;
    }
    if (bizNo) {
      params.bizNo = bizNo;
    }

    const pageData = await getOssFilePageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

/** 查询 */
function handleSearch() {
  pager.current = 1;
  loadData();
}

/** 重置 */
function handleReset() {
  queryForm.nameLike = undefined;
  queryForm.fileType = undefined;
  queryForm.providerId = undefined;
  queryForm.bucketId = undefined;
  queryForm.bizType = undefined;
  queryForm.bizNo = undefined;
  handleSearch();
}

/** 分页变化 */
function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情抽屉 */
function openDetail(row: OssFileDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开上传文件抽屉 */
function openUpload() {
  uploadOpen.value = true;
}

/** 上传成功：关闭抽屉并刷新列表 */
function handleUploadSuccess() {
  uploadOpen.value = false;
  loadData();
}

/** 取消上传：仅关闭抽屉 */
function handleUploadCancel() {
  uploadOpen.value = false;
}

/**
 * 下载文件：先经 /oss/get-urls 将记录访问地址换为可访问地址，
 * 再通过隐藏 iframe 直接触发浏览器下载（不弹窗、不离开当前页面）
 */
async function handleDownload(row: OssFileDTO) {
  const url = row.url?.trim();
  if (!url) {
    message.warning('该文件没有访问 URL，无法下载');
    return;
  }
  downloadingId.value = row.id;
  try {
    const urlMap = await getOssUrlsApi([url]);
    const accessibleUrl = urlMap[url] ?? url;
    triggerDownloadViaIframe(accessibleUrl, row.name?.trim());
    message.success('已开始下载');
  } catch (error) {
    console.error('[oss file] 下载失败:', error);
    message.error('下载失败，请稍后重试');
  } finally {
    downloadingId.value = undefined;
  }
}

/**
 * 通过隐藏 iframe 触发浏览器下载：避免弹窗拦截，也不会导航离开当前页面。
 * 若服务端返回 Content-Disposition: attachment 则直接下载，否则在 iframe 内预览。
 */
function triggerDownloadViaIframe(targetUrl: string, fileName?: string): void {
  const iframe = document.createElement('iframe');
  iframe.style.display = 'none';
  iframe.title = fileName || 'download';
  iframe.src = targetUrl;
  document.body.append(iframe);
  // 下载发起后延时清理，避免 DOM 中堆积隐藏 iframe
  window.setTimeout(() => iframe.remove(), 60_000);
}

onMounted(() => {
  loadData();
  // 字典走 web-options 缓存，内部含内置兜底，不会抛错
  getOssFileTypeOptions().then((options) => {
    fileTypeOptions.value = options;
  });
  getOssProviderListApi({ limitSize: 200 })
    .then((list) => {
      providerOptions.value = list ?? [];
    })
    .catch(() => {
      providerOptions.value = [];
    });
  getOssProviderTypeOptions().then((options) => {
    providerTypeOptions.value = options;
  });
  // 桶全量拉一次（最多 200 条）用于表格与筛选的名称映射
  getOssBucketPageApi({ page: 1, pageSize: 200 })
    .then((pageData) => {
      buckets.value = pageData.records ?? [];
    })
    .catch(() => {
      buckets.value = [];
    });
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
            class="w-44"
            placeholder="请输入文件名"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="文件分类" name="fileType">
          <Select
            v-model:value="queryForm.fileType"
            allow-clear
            class="w-36"
            placeholder="请选择分类"
            :options="fileTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="所属服务商" name="providerId">
          <Select
            v-model:value="queryForm.providerId"
            allow-clear
            class="w-44"
            placeholder="请选择服务商"
            :options="providerOptions.map((item) => ({ label: providerLabel(item.id), value: item.id }))"
          />
        </Form.Item>
        <Form.Item label="所属桶" name="bucketId">
          <Select
            v-model:value="queryForm.bucketId"
            allow-clear
            class="w-40"
            placeholder="请选择桶"
            :options="bucketOptions"
          />
        </Form.Item>
        <Form.Item label="业务类型" name="bizType">
          <Input
            v-model:value="queryForm.bizType"
            allow-clear
            class="w-36"
            placeholder="如 avatar"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="业务单号" name="bizNo">
          <Input
            v-model:value="queryForm.bizNo"
            allow-clear
            class="w-40"
            placeholder="请输入业务单号"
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

      <!-- 表头上传 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openUpload">上传文件</Button>
      </div>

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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'name'">
            <span :title="record.name || '-'">{{ record.name || '-' }}</span>
          </template>
          <template v-if="column.key === 'fileType'">
            <Tag>{{ fileTypeText(record.fileType) }}</Tag>
          </template>
          <template v-if="column.key === 'size'">
            {{ fileSizeText(record.size) }}
          </template>
          <template v-if="column.key === 'providerId'">
            {{ providerName(record.providerId) }}
          </template>
          <template v-if="column.key === 'bucketId'">
            {{ bucketAlias(record.bucketId) }}
          </template>
          <template v-if="column.key === 'uploadTime'">
            {{ formatDateTime(record.uploadTime) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as OssFileDTO)">
                详情
              </Button>
              <Button
                size="small"
                type="link"
                :loading="downloadingId === record.id"
                @click="handleDownload(record as OssFileDTO)"
              >
                下载
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="文件详情"
      width="760px"
    >
      <OssFileDetail :id="detailId" />
    </Drawer>

    <!-- 上传文件抽屉（v-if 重建保证每次打开重置状态） -->
    <Drawer
      v-model:open="uploadOpen"
      placement="right"
      title="上传文件"
      width="640px"
    >
      <OssFileUpload
        v-if="uploadOpen"
        @cancel="handleUploadCancel"
        @success="handleUploadSuccess"
      />
      <template #footer>
        <Space>
          <Button @click="uploadOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

  </Page>
</template>
