<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MerchantDTO,
  MerchantFeature,
  MerchantPageQuery,
  MerchantType,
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
  getMerchantPageApi,
  getMerchantStatusOptions,
  getMerchantWebOptionsApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import MerchantDetail from './detail.vue';
import MerchantUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
  type?: MerchantType;
}>({
  code: undefined,
  nameLike: undefined,
  type: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MerchantDTO[]>([]);
const total = ref(0);

/** 下拉字典 */
const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点开递增，强制重新查询 */
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MerchantUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '商户编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: '商户名称', minWidth: 160 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 100 },
  { dataIndex: 'contact', key: 'contact', title: '联系人/电话', width: 170 },
  { dataIndex: 'address', key: 'address', title: '门店地址', minWidth: 220 },
  { dataIndex: 'features', key: 'features', title: '门店能力', width: 170 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 130,
  },
];

function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

/** 地址简写：省市区 + 详细地址 */
function addressText(row: MerchantDTO) {
  const text = [row.province, row.city, row.district, row.detail]
    .filter((item) => !!item)
    .join(' ');
  return text || '-';
}

function featureText(feature: MerchantFeature) {
  return optionText(featureOptions.value, feature);
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, status, type } = queryForm;
    const params: MerchantPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) params.code = code;
    if (nameLike) params.nameLike = nameLike;
    if (type) params.type = type;
    if (status) params.status = status;
    const pageData = await getMerchantPageApi(params);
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
  queryForm.code = undefined;
  queryForm.nameLike = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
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

/** 打开详情：每次点开都重新挂载，保证重新查询 */
function openDetail(row: MerchantDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MerchantDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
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
  getMerchantStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMerchantWebOptionsApi()
    .then((groups) => {
      typeOptions.value = groups.types ?? [];
      featureOptions.value = groups.features ?? [];
    })
    .catch(() => {
      // 字典失败时回退原始编码展示
    });
});
</script>

<template>
  <Page>
    <Card>
      <Form
        class="mb-4 flex flex-wrap gap-3"
        layout="inline"
        :model="queryForm"
      >
        <Form.Item label="商户编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="请输入商户编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="商户名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-48"
            placeholder="请输入商户名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
            placeholder="请选择类型"
            :options="
              typeOptions.map((item) => ({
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
            class="w-32"
            placeholder="请选择状态"
            :options="
              statusOptions.map((item) => ({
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

      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增商户</Button>
      </div>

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
        :scroll="{ x: 1400 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ optionText(typeOptions, (record as MerchantDTO).type) }}
          </template>
          <template v-if="column.key === 'contact'">
            <div>{{ (record as MerchantDTO).contactName || '-' }}</div>
            <div class="text-xs text-muted-foreground">
              {{ (record as MerchantDTO).phone || '-' }}
            </div>
          </template>
          <template v-if="column.key === 'address'">
            {{ addressText(record as MerchantDTO) }}
          </template>
          <template v-if="column.key === 'features'">
            <Space
              v-if="(record as MerchantDTO).features?.length"
              :size="4"
              wrap
            >
              <Tag
                v-for="feature in (record as MerchantDTO).features"
                :key="feature"
                color="blue"
              >
                {{ featureText(feature) }}
              </Tag>
            </Space>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'priority'">
            {{ (record as MerchantDTO).priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as MerchantDTO).status === 'ENABLE'
                  ? 'success'
                  : 'error'
              "
            >
              {{ optionText(statusOptions, (record as MerchantDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as MerchantDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as MerchantDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as MerchantDTO)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="商户详情"
      width="720px"
    >
      <MerchantDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增商户' : '修改商户'"
      width="760px"
    >
      <MerchantUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">
            取消
          </Button>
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
