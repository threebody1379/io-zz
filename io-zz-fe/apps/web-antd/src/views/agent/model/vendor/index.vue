<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  VendorDTO,
  VendorPageQuery,
  VendorProtocolType,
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

import { getVendorPageApi, getVendorProtocolTypeOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import VendorDetail from './detail.vue';
import VendorUpsert from './upsert.vue';

const queryForm = reactive<{
  status?: EnableStatus;
  protocolType?: VendorProtocolType;
  code?: string;
  nameLike?: string;
}>({
  status: undefined,
  protocolType: undefined,
  code: undefined,
  nameLike: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<VendorDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const protocolTypeOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

/** 协议类型中文文案（derive 自 options），兜底直接显示原值 */
function protocolTypeText(type?: VendorProtocolType) {
  return (
    protocolTypeOptions.value.find((item) => item.code === type)?.name ??
    type ??
    '-'
  );
}

/** 状态文案（ENABLE/DISABLE → 启用/禁用） */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

const columns: TableColumnsType = [
  {
    dataIndex: 'name',
    key: 'name',
    title: '厂商名称',
    width: 200,
    ellipsis: true,
  },
  { dataIndex: 'code', key: 'code', title: '厂商编码', width: 160 },
  {
    dataIndex: 'protocolType',
    key: 'protocolType',
    title: '协议类型',
    width: 180,
  },
  {
    dataIndex: 'baseUrl',
    key: 'baseUrl',
    title: '基础接口地址',
    width: 260,
    ellipsis: true,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 160,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const { status, protocolType, code, nameLike } = queryForm;
    const params: VendorPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (status) {
      params.status = status;
    }
    if (protocolType) {
      params.protocolType = protocolType;
    }
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    const pageData = await getVendorPageApi(params);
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
  queryForm.status = undefined;
  queryForm.protocolType = undefined;
  queryForm.code = undefined;
  queryForm.nameLike = undefined;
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

function openDetail(row: VendorDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: VendorDTO) {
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
const upsertRef = ref<InstanceType<typeof VendorUpsert>>();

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

onMounted(() => {
  loadData();
  getVendorProtocolTypeOptions().then((options) => {
    protocolTypeOptions.value = options;
  });
  // 状态选项：复用通用启用/禁用字典
  statusOptions.value = [
    { code: 'ENABLE', name: '启用' },
    { code: 'DISABLE', name: '禁用' },
  ];
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form
        class="mb-4 flex flex-wrap gap-3"
        layout="inline"
        :model="queryForm"
      >
        <Form.Item label="名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="厂商名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="厂商编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="协议类型" name="protocolType">
          <Select
            v-model:value="queryForm.protocolType"
            allow-clear
            class="w-44"
            placeholder="请选择协议类型"
            :options="
              protocolTypeOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
            @change="handleSearch"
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

      <!-- 表头新增 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增厂商</Button>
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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'protocolType'">
            {{ protocolTypeText((record as VendorDTO).protocolType) }}
          </template>
          <template v-if="column.key === 'baseUrl'">
            <span :title="(record as VendorDTO).baseUrl || '-'">
              {{ (record as VendorDTO).baseUrl || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as VendorDTO).status === 'ENABLE'
                  ? 'success'
                  : 'default'
              "
            >
              {{ statusText((record as VendorDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as VendorDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as VendorDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as VendorDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as VendorDTO)"
              >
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
      title="厂商详情"
      width="720px"
    >
      <VendorDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增厂商' : '修改厂商'"
      width="560px"
    >
      <VendorUpsert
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
