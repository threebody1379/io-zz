<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ShortUrlRuleDTO,
  ShortUrlRulePageQuery,
  ShortUrlRuleStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getShortUrlRulePageApi,
  getShortUrlRuleStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import ShortUrlRuleDetail from './detail.vue';
import ShortUrlRuleUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: ShortUrlRuleStatus;
}>({
  nameLike: undefined,
  code: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<ShortUrlRuleDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '规则名称', width: 160 },
  { dataIndex: 'code', key: 'code', title: '规则编码', width: 180 },
  { dataIndex: 'originalHost', key: 'originalHost', title: '原始主机域名', width: 220, ellipsis: true },
  { dataIndex: 'shortCodeHost', key: 'shortCodeHost', title: '短码主机域名', width: 220, ellipsis: true },
  { dataIndex: 'expireSec', key: 'expireSec', title: '过期时长', width: 130 },
  { dataIndex: 'maxAccessLimit', key: 'maxAccessLimit', title: '最大访问次数', width: 130 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 160 },
];

function statusText(status?: ShortUrlRuleStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: ShortUrlRuleStatus) {
  switch (status) {
    case 'ENABLE':
      return 'success';
    case 'DISABLE':
      return 'default';
    default:
      return 'default';
  }
}

function expireText(sec?: number) {
  if (sec === undefined || sec === null || sec <= 0) {
    return '长期有效';
  }
  if (sec >= 86400) {
    return `${Math.floor(sec / 86400)} 天`;
  }
  if (sec >= 3600) {
    return `${Math.floor(sec / 3600)} 小时`;
  }
  if (sec >= 60) {
    return `${Math.floor(sec / 60)} 分钟`;
  }
  return `${sec} 秒`;
}

function accessText(limit?: number) {
  if (limit === undefined || limit === null || limit <= 0) {
    return '不限制';
  }
  return `${limit} 次`;
}

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, code, status } = queryForm;
    const params: ShortUrlRulePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (code) {
      params.code = code;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getShortUrlRulePageApi(params);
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
  queryForm.code = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: ShortUrlRuleDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: ShortUrlRuleDTO) {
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

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof ShortUrlRuleUpsert>>();

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadData();
  getShortUrlRuleStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="规则名称模糊匹配"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input v-model:value="queryForm.code" allow-clear class="w-44" placeholder="规则编码" />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-40"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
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
        <Button type="primary" @click="openCreate">新增规则</Button>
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
          <template v-if="column.key === 'expireSec'">
            {{ expireText((record as ShortUrlRuleDTO).expireSec) }}
          </template>
          <template v-if="column.key === 'maxAccessLimit'">
            {{ accessText((record as ShortUrlRuleDTO).maxAccessLimit) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as ShortUrlRuleDTO).status)">
              {{ statusText((record as ShortUrlRuleDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as ShortUrlRuleDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as ShortUrlRuleDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as ShortUrlRuleDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as ShortUrlRuleDTO)">
                修改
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
      title="规则详情"
      width="720px"
    >
      <ShortUrlRuleDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增规则' : '修改规则'"
      width="560px"
    >
      <ShortUrlRuleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
