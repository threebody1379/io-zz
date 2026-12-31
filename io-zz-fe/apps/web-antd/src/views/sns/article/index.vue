<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  SnsAccountDTO,
  SnsArticleDTO,
  SnsArticlePageQuery,
  SnsArticlePlatform,
  SnsArticleStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getSnsAccountListApi,
  getSnsAccountPlatformOptions,
  getSnsArticlePageApi,
  getSnsArticleStatusOptions,
  publishSnsArticleApi,
  SNS_ARTICLE_CONTENT_TYPE_OPTIONS,
  SNS_ARTICLE_STATUS_OPTIONS,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import SnsArticleDetail from './detail.vue';
import SnsArticleUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  accountId?: number;
  platform?: SnsArticlePlatform;
  status?: SnsArticleStatus;
  titleLike?: string;
}>({
  accountId: undefined,
  platform: undefined,
  status: undefined,
  titleLike: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const publishingId = ref<number>();
const records = ref<SnsArticleDTO[]>([]);
const total = ref(0);

const platformOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>(SNS_ARTICLE_STATUS_OPTIONS);
const accountOptions = ref<SnsAccountDTO[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailStatus = ref<SnsArticleStatus>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof SnsArticleUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'title', key: 'title', title: '标题', minWidth: 180 },
  {
    dataIndex: 'accountName',
    key: 'accountId',
    title: '所属账号',
    minWidth: 150,
  },
  { dataIndex: 'platform', key: 'platform', title: '平台', width: 110 },
  {
    dataIndex: 'contentType',
    key: 'contentType',
    title: '正文格式',
    width: 140,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  {
    dataIndex: 'platformArticleId',
    key: 'platformArticleId',
    title: '平台文章ID',
    minWidth: 180,
  },
  {
    dataIndex: 'publishTime',
    key: 'publishTime',
    title: '发布时间',
    width: 180,
  },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 200,
  },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusColor(status?: SnsArticleStatus) {
  if (status === 'PUBLISHED') return 'success';
  if (status === 'PUBLISH_FAILED') return 'error';
  if (status === 'PUBLISHING') return 'processing';
  return 'default';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: SnsArticlePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.accountId) params.accountId = queryForm.accountId;
    if (queryForm.platform) params.platform = queryForm.platform;
    if (queryForm.status) params.status = queryForm.status;
    if (queryForm.titleLike?.trim())
      params.titleLike = queryForm.titleLike.trim();
    const pageData = await getSnsArticlePageApi(params);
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
  queryForm.accountId = undefined;
  queryForm.platform = undefined;
  queryForm.status = undefined;
  queryForm.titleLike = undefined;
  handleSearch();
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 发布：失败不抛异常，读返回的 publishError 提示，列表保留失败记录供重试 */
async function handlePublish(row: SnsArticleDTO) {
  if (!row.id) {
    return;
  }
  publishingId.value = row.id;
  try {
    const result = await publishSnsArticleApi(row.id);
    if (result.status === 'PUBLISH_FAILED') {
      message.warning(
        `发布失败：${result.publishError || '请检查账号配置后重试'}`,
      );
    } else {
      message.success('发布成功');
    }
    loadData();
  } finally {
    publishingId.value = undefined;
  }
}

function openDetail(row: SnsArticleDTO) {
  detailId.value = row.id;
  detailStatus.value = row.status;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: SnsArticleDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getSnsAccountPlatformOptions()
    .then((options) => {
      platformOptions.value = options;
    })
    .catch(() => {
      platformOptions.value = [];
    });
  getSnsArticleStatusOptions()
    .then((options) => {
      statusOptions.value = options;
    })
    .catch(() => {
      statusOptions.value = SNS_ARTICLE_STATUS_OPTIONS;
    });
  getSnsAccountListApi({ limitSize: 200 })
    .then((list) => {
      accountOptions.value = list ?? [];
    })
    .catch(() => {
      accountOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          草稿发布失败可在列表重试；平台、所属账号创建后不可修改
        </span>
      </template>
      <Form.Item label="所属账号" name="accountId">
        <Select
          v-model:value="queryForm.accountId"
          allow-clear
          class="w-full sm:w-48"
          placeholder="请选择账号"
          :options="
            accountOptions.map((item) => ({
              label: item.nickname || item.platformAccountId,
              value: item.id,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="平台" name="platform">
        <Select
          v-model:value="queryForm.platform"
          allow-clear
          class="w-full sm:w-32"
          placeholder="请选择平台"
          :options="
            platformOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-full sm:w-32"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="标题" name="titleLike">
        <Input
          v-model:value="queryForm.titleLike"
          allow-clear
          class="w-full sm:w-48"
          placeholder="标题模糊匹配"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增文章</Button>
      </template>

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
        :scroll="{ x: 'max-content' }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'platform'">
            {{ optionText(platformOptions, record.platform) }}
          </template>
          <template v-if="column.key === 'contentType'">
            {{
              optionText(SNS_ARTICLE_CONTENT_TYPE_OPTIONS, record.contentType)
            }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor(record.status as SnsArticleStatus)">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template
            v-if="column.key === 'publishTime' || column.key === 'createTime'"
          >
            {{
              formatDateTime(record[column.key as 'publishTime' | 'createTime'])
            }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as SnsArticleDTO)"
                >详情</Button
              >
              <Button
                v-if="
                  record.status === 'DRAFT' ||
                  record.status === 'PUBLISH_FAILED'
                "
                size="small"
                type="link"
                @click="openEdit(record as SnsArticleDTO)"
              >
                修改
              </Button>
              <Popconfirm
                v-if="
                  record.status === 'DRAFT' ||
                  record.status === 'PUBLISH_FAILED'
                "
                title="确认发布该文章？"
                description="将调用平台接口，失败后可在列表重试"
                @confirm="handlePublish(record as SnsArticleDTO)"
              >
                <Button
                  size="small"
                  type="link"
                  :loading="publishingId === record.id"
                  :disabled="publishingId !== undefined"
                >
                  发布
                </Button>
              </Popconfirm>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="文章详情"
      width="min(560px, 100vw)"
    >
      <SnsArticleDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button
            v-if="detailStatus === 'DRAFT' || detailStatus === 'PUBLISH_FAILED'"
            type="primary"
            @click="goEditFromDetail"
          >
            修改
          </Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增文章' : '修改文章'"
      width="min(620px, 100vw)"
    >
      <SnsArticleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
