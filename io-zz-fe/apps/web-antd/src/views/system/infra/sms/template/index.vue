<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  SmsTemplateDTO,
  SmsTemplatePageQuery,
  SmsTemplateStatus,
  SmsTemplateType,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Form, Input, Menu, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  formatRateLimitRule,
  getSmsTemplatePageApi,
  getSmsTemplateStatusOptions,
  getSmsTemplateTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import SmsTemplateDetail from './detail.vue';
import SmsTemplateTest from './test.vue';
import SmsTemplateUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: SmsTemplateStatus;
  type?: SmsTemplateType;
}>({
  nameLike: undefined,
  code: undefined,
  type: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<SmsTemplateDTO[]>([]);
const total = ref(0);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const testOpen = ref(false);
const testTemplate = ref<SmsTemplateDTO>();

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '模板名称', width: 180 },
  { dataIndex: 'code', key: 'code', title: '模板编码', width: 160 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  { dataIndex: 'content', key: 'content', title: '模板内容', width: 260, ellipsis: true },
  { dataIndex: 'providerText', key: 'providerText', title: '关联供应商', width: 200, ellipsis: true },
  { dataIndex: 'maxRetryCount', key: 'maxRetryCount', title: '最大重试', width: 100 },
  { dataIndex: 'limitRuleText', key: 'limitRuleText', title: '限流规则', width: 200, ellipsis: true },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 220,
  },
];

function typeText(type?: SmsTemplateType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: SmsTemplateStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: SmsTemplateStatus) {
  switch (status) {
    case 'DISABLED':
      return 'default';
    case 'ENABLED':
      return 'success';
    case 'PENDING':
      return 'warning';
    default:
      return 'default';
  }
}

/** 展示模板绑定的供应商：优先使用后端回填的 providerMap 名称 */
function providerText(row: SmsTemplateDTO) {
  const metas = row.providers ?? [];
  if (!metas.length) {
    return '-';
  }
  return metas
    .map((meta) => row.providerMap?.[meta.code ?? '']?.name ?? meta.name ?? meta.code ?? '')
    .filter(Boolean)
    .join('、');
}

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, code, type, status } = queryForm;
    const params: SmsTemplatePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (code) {
      params.code = code;
    }
    if (type) {
      params.type = type;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getSmsTemplatePageApi(params);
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
  queryForm.type = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: SmsTemplateDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: SmsTemplateDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openTest(row: SmsTemplateDTO) {
  testTemplate.value = row;
  testOpen.value = true;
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
const upsertRef = ref<InstanceType<typeof SmsTemplateUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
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

/** 测试发送表单实例：抽屉底栏按钮通过它提交 */
const testRef = ref<InstanceType<typeof SmsTemplateTest>>();

/** 底栏发送：校验与提交由表单组件内部完成，成功后关闭抽屉 */
async function handleTestSave() {
  await testRef.value?.submit();
}

function handleTestSuccess() {
  testOpen.value = false;
}

function handleTestCancel() {
  testOpen.value = false;
}

onMounted(() => {
  loadData();
  getSmsTemplateTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getSmsTemplateStatusOptions().then((options) => {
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
            placeholder="模板名称模糊匹配"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input v-model:value="queryForm.code" allow-clear class="w-44" placeholder="模板编码" />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-40"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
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
        <Button type="primary" @click="openCreate">新增模板</Button>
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
          <template v-if="column.key === 'type'">
            <Tag color="blue">{{ typeText((record as SmsTemplateDTO).type) }}</Tag>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as SmsTemplateDTO).status)">
              {{ statusText((record as SmsTemplateDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'content'">
            <span :title="(record as SmsTemplateDTO).content || '-'">
              {{ (record as SmsTemplateDTO).content || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'limitRuleText'">
            <span :title="formatRateLimitRule((record as SmsTemplateDTO).limitRule)">
              {{ formatRateLimitRule((record as SmsTemplateDTO).limitRule) || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'providerText'">
            <span :title="providerText(record as SmsTemplateDTO)">
              {{ providerText(record as SmsTemplateDTO) }}
            </span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as SmsTemplateDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as SmsTemplateDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="test" @click="openTest(record as SmsTemplateDTO)">测试</Menu.Item>
                    <Menu.Item key="edit" @click="openEdit(record as SmsTemplateDTO)">修改</Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="模板详情" width="720px">
      <SmsTemplateDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增模板' : '修改模板'"
      width="720px"
    >
      <SmsTemplateUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 测试发送抽屉 -->
    <Drawer
      v-model:open="testOpen"
      placement="right"
      title="测试发送"
      width="520px"
    >
      <SmsTemplateTest
        v-if="testOpen"
        ref="testRef"
        :template="testTemplate"
        @success="handleTestSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!testRef?.saving" @click="handleTestCancel">取消</Button>
          <Button :loading="!!testRef?.saving" type="primary" @click="handleTestSave">
            发送
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
