<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AnnounceDTO,
  AnnounceScope,
  AnnounceStatus,
  AnnounceUpsertParams,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  message,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getAnnounceBizTypeOptions,
  getAnnounceDetailApi,
  getAnnouncePageApi,
  getAnnounceScopeOptions,
  getAnnounceStatusOptions,
  upsertAnnounceApi,
} from '#/api';
import { formatDateTime, DATE_TIME_FORMAT_ISO } from '#/utils/time';

import dayjs from 'dayjs';

import AnnounceDetail from './detail.vue';
import AnnounceUpsert from './upsert.vue';

const queryForm = reactive<{
  bizType?: string;
  scope?: AnnounceScope;
  status?: AnnounceStatus;
  titleLike?: string;
}>({
  bizType: undefined,
  scope: undefined,
  status: undefined,
  titleLike: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<AnnounceDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const scopeOptions = ref<WebOption[]>([]);
const bizTypeOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const columns: TableColumnsType = [
  {
    dataIndex: 'title',
    key: 'title',
    title: '标题',
    width: 220,
    ellipsis: true,
  },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'scope', key: 'scope', title: '可见范围', width: 110 },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 90 },
  {
    dataIndex: 'publishTime',
    key: 'publishTime',
    title: '发布时间',
    width: 180,
  },
  { dataIndex: 'expireTime', key: 'expireTime', title: '过期时间', width: 180 },
  { dataIndex: 'viewCount', key: 'viewCount', title: '阅读量', width: 90 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 230,
  },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusText(status?: AnnounceStatus) {
  return optionText(statusOptions.value, status);
}

function statusColor(status?: AnnounceStatus) {
  return status === 'PUBLISHED'
    ? 'success'
    : status === 'CANCELLED'
      ? 'error'
      : 'default';
}

function scopeText(scope?: AnnounceScope) {
  return optionText(scopeOptions.value, scope);
}

async function loadData() {
  loading.value = true;
  try {
    const { bizType, scope, status, titleLike } = queryForm;
    const params = {
      page: pager.current,
      pageSize: pager.pageSize,
    } as {
      bizType?: string;
      page: number;
      pageSize: number;
      scope?: AnnounceScope;
      status?: AnnounceStatus;
      titleLike?: string;
    };
    if (bizType) {
      params.bizType = bizType;
    }
    if (titleLike) {
      params.titleLike = titleLike;
    }
    if (status) {
      params.status = status;
    }
    if (scope) {
      params.scope = scope;
    }
    const pageData = await getAnnouncePageApi(params);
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
  queryForm.bizType = undefined;
  queryForm.titleLike = undefined;
  queryForm.status = undefined;
  queryForm.scope = undefined;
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

function openDetail(row: AnnounceDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: AnnounceDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

const upsertRef = ref<InstanceType<typeof AnnounceUpsert>>();

function handleUpsertSave() {
  upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

function handleUpsertCancel() {
  upsertOpen.value = false;
}

/** 正在变更状态的公告 ID（避免同行动作重复点击） */
const updatingId = ref<number>();

/** 草稿 → 发布 */
function handlePublish(row: AnnounceDTO) {
  changeStatus(row, 'PUBLISHED', '发布');
}

/** 已发布 → 撤销（置为已取消） */
function handleRevoke(row: AnnounceDTO) {
  changeStatus(row, 'CANCELLED', '撤销');
}

/**
 * 通过 upsert 接口更新公告状态
 * @description 列表记录可能缺 content/scopeIds 等字段，先拉详情取完整数据，
 * 再整条 upsert（仅变更 status），expireTime 按后端 ISO 要求重新序列化
 */
async function changeStatus(
  row: AnnounceDTO,
  status: AnnounceStatus,
  actionLabel: string,
) {
  if (row.id === undefined) {
    return;
  }
  updatingId.value = row.id;
  try {
    const detail = await getAnnounceDetailApi(row.id);
    const params: AnnounceUpsertParams = {
      id: detail.id,
      bizType: detail.bizType,
      title: detail.title,
      content: detail.content,
      status,
      scope: detail.scope ?? 'ALL',
      scopeIds: detail.scopeIds ?? [],
      priority: detail.priority ?? 0,
      features: detail.features,
    };
    if (detail.expireTime) {
      params.expireTime = dayjs(detail.expireTime.replace(' ', 'T')).format(
        DATE_TIME_FORMAT_ISO,
      );
    }
    if (detail.publishTime) {
      params.publishTime = dayjs(detail.publishTime.replace(' ', 'T')).format(
        DATE_TIME_FORMAT_ISO,
      );
    }
    await upsertAnnounceApi(params);
    message.success(`${actionLabel}成功`);
    loadData();
  } catch {
    message.error(`${actionLabel}失败`);
  } finally {
    updatingId.value = undefined;
  }
}

onMounted(() => {
  loadData();
  getAnnounceStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getAnnounceScopeOptions().then((options) => {
    scopeOptions.value = options;
  });
  getAnnounceBizTypeOptions().then((options) => {
    bizTypeOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <Alert
        class="mb-4 [&_.ant-alert-description]:text-xs"
        message="公告管理"
        show-icon
        type="info"
      >
        <template #description>
          维护系统公告/通知：支持草稿、发布、取消三态；可见范围可指定全部用户、指定机构或指定用户；
          支持置顶与弹窗特性，并可设置发布与过期时间。
        </template>
      </Alert>

      <!-- 查询区 -->
      <Form
        class="mb-4 flex flex-wrap gap-3"
        layout="inline"
        :model="queryForm"
      >
        <Form.Item label="标题" name="titleLike">
          <Input
            v-model:value="queryForm.titleLike"
            allow-clear
            class="w-48"
            placeholder="请输入公告标题"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="业务类型" name="bizType">
          <Select
            v-model:value="queryForm.bizType"
            allow-clear
            class="w-44"
            placeholder="请选择业务类型"
            :options="
              bizTypeOptions.map((item) => ({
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
            class="w-36"
            placeholder="请选择状态"
            :options="
              statusOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item label="可见范围" name="scope">
          <Select
            v-model:value="queryForm.scope"
            allow-clear
            class="w-36"
            placeholder="请选择范围"
            :options="
              scopeOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 表头新增 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增公告</Button>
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
        :scroll="{ x: 1500 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'title'">
            <span :title="(record as AnnounceDTO).title || '-'">
              {{ (record as AnnounceDTO).title || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as AnnounceDTO).status)">
              {{ statusText((record as AnnounceDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'scope'">
            {{ scopeText((record as AnnounceDTO).scope) }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ (record as AnnounceDTO).priority ?? 0 }}
          </template>
          <template v-if="column.key === 'publishTime'">
            {{ formatDateTime((record as AnnounceDTO).publishTime) }}
          </template>
          <template v-if="column.key === 'expireTime'">
            {{ formatDateTime((record as AnnounceDTO).expireTime) }}
          </template>
          <template v-if="column.key === 'viewCount'">
            {{ (record as AnnounceDTO).viewCount ?? 0 }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as AnnounceDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as AnnounceDTO)"
              >
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as AnnounceDTO)">修改</Menu.Item>
                    <Menu.Item
                      v-if="(record as AnnounceDTO).status === 'DRAFT'"
                      key="publish"
                      @click="handlePublish(record as AnnounceDTO)"
                    >
                      发布
                    </Menu.Item>
                    <Menu.Item
                      v-if="(record as AnnounceDTO).status === 'PUBLISHED'"
                      key="revoke"
                      danger
                      @click="handleRevoke(record as AnnounceDTO)"
                    >
                      撤销
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="公告详情"
      width="720px"
    >
      <AnnounceDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改抽屉 -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增公告' : '修改公告'"
      width="640px"
    >
      <AnnounceUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel"
            >取消</Button
          >
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
