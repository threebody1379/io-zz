<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MerchantDTO,
  MerchantStoreDTO,
  MerchantStorePageQuery,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { useRoute } from 'vue-router';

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
  getMerchantListApi,
  getMerchantStorePageApi,
  getMerchantStoreStatusOptions,
  getMerchantStoreWebOptionsApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import StoreDetail from './detail.vue';
import StoreUpsert from './upsert.vue';

const route = useRoute();

/** 查询表单（商户详情页跳来时带 merchantId） */
const queryForm = reactive<{
  code?: string;
  merchantId?: number;
  nameLike?: string;
  status?: EnableStatus;
}>({
  merchantId: Number(route.query.merchantId) || undefined,
  code: undefined,
  nameLike: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MerchantStoreDTO[]>([]);
const total = ref(0);

/** 下拉字典 */
const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const merchantOptions = ref<MerchantDTO[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertMerchantId = ref<number>();
const upsertRef = ref<InstanceType<typeof StoreUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'merchantName', key: 'merchantName', title: '归属商户', width: 160 },
  { dataIndex: 'code', key: 'code', title: '门店编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: '门店名称', minWidth: 170 },
  { dataIndex: 'address', key: 'address', title: '门店地址', minWidth: 200 },
  { dataIndex: 'businessHours', key: 'businessHours', title: '营业时间', width: 140 },
  { dataIndex: 'features', key: 'features', title: '门店能力', width: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 140,
  },
];

function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

function merchantName(id?: number) {
  return merchantOptions.value.find((e) => e.id === id)?.name ?? (id ? `#${id}` : '-');
}

function addressText(row: MerchantStoreDTO) {
  return [row.province, row.city, row.district, row.town, row.detail]
    .filter(Boolean)
    .join(' ');
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { merchantId, code, nameLike, status } = queryForm;
    const params: MerchantStorePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
      needMerchant: true,
    };
    if (merchantId) params.merchantId = merchantId;
    if (code) params.code = code;
    if (nameLike) params.nameLike = nameLike;
    if (status) params.status = status;
    const pageData = await getMerchantStorePageApi(params);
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
  queryForm.merchantId = undefined;
  queryForm.code = undefined;
  queryForm.nameLike = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: MerchantStoreDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertMerchantId.value = queryForm.merchantId;
  upsertOpen.value = true;
}

function openEdit(row: MerchantStoreDTO) {
  upsertId.value = row.id;
  upsertMerchantId.value = row.merchantId;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getMerchantStoreStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMerchantStoreWebOptionsApi()
    .then((groups) => {
      featureOptions.value = groups.features ?? [];
    })
    .catch(() => {
      // 字典失败时回退原始编码展示
    });
  getMerchantListApi({ limitSize: 200 })
    .then((list) => {
      merchantOptions.value = list;
    })
    .catch(() => {
      // 商户下拉失败时列表仍可用
    });
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="归属商户" name="merchantId">
          <Select
            v-model:value="queryForm.merchantId"
            allow-clear
            class="w-48"
            placeholder="请选择商户"
            :options="
              merchantOptions.map((item) => ({
                label: item.name,
                value: item.id,
              }))
            "
          />
        </Form.Item>
        <Form.Item label="门店编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="请输入门店编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="门店名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="请输入门店名称"
            @press-enter="handleSearch"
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
        <Button type="primary" @click="openCreate">新增门店</Button>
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
          <template v-if="column.key === 'merchantName'">
            {{ (record as MerchantStoreDTO).merchantName || merchantName((record as MerchantStoreDTO).merchantId) }}
          </template>
          <template v-if="column.key === 'address'">
            {{ addressText(record as MerchantStoreDTO) || '-' }}
          </template>
          <template v-if="column.key === 'features'">
            <Space v-if="(record as MerchantStoreDTO).features?.length" :size="4">
              <Tag
                v-for="code in (record as MerchantStoreDTO).features"
                :key="code"
                color="blue"
              >
                {{ optionText(featureOptions, code) }}
              </Tag>
            </Space>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as MerchantStoreDTO).status === 'ENABLE' ? 'success' : 'error'
              "
            >
              {{ optionText(statusOptions, (record as MerchantStoreDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as MerchantStoreDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as MerchantStoreDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as MerchantStoreDTO)"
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
      title="门店详情"
      width="720px"
    >
      <StoreDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增门店' : '修改门店'"
      width="720px"
    >
      <StoreUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :merchant-id="upsertMerchantId"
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
