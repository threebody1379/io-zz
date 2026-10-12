<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AlcType,
  EnableStatus,
  OssBucketPageQuery,
  OssProviderBucketDTO,
  OssProviderDTO,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';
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
  getAlcTypeOptions,
  getOssBucketPageApi,
  getOssBucketStatusOptions,
  getOssProviderListApi,
  getOssProviderTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import OssBucketDetail from './detail.vue';
import OssBucketUpsert from './upsert.vue';

const props = defineProps<{
  /** 嵌入模式：不渲染页面级容器，由父组件 Drawer 承载 */
  embedded?: boolean;
  /** 所属服务商 ID（嵌入模式由父组件传入；独立页面模式由页面内下拉选择） */
  providerId?: number;
}>();

const route = useRoute();

/** 独立页面模式下下拉选中的服务商 */
const selectedProviderId = ref<number>();

/** 实际生效的服务商 ID：嵌入模式以父组件传入为准，独立页面以页面内选择为准 */
const effectiveProviderId = computed<number | undefined>(
  () => props.providerId ?? selectedProviderId.value,
);

/** 查询表单 */
const queryForm = reactive<{
  alcType?: AlcType;
  alias?: string;
  status?: EnableStatus;
}>({
  alcType: undefined,
  alias: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<OssProviderBucketDTO[]>([]);
const total = ref(0);

/** 服务商下拉选项（桶挂在服务商下） */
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

/** 当前生效服务商名称（详情/表单展示用） */
const currentProviderName = computed(() => providerLabel(effectiveProviderId.value));

/** 桶状态/访问权限下拉选项 */
const statusOptions = ref<WebOption[]>([]);
const alcTypeOptions = ref<WebOption[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的桶 ID，undefined 表示新增 */
const upsertId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'alias', key: 'alias', title: '桶别名', width: 140 },
  { dataIndex: 'name', key: 'name', title: '桶名称', width: 240 },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 100 },
  { dataIndex: 'alcType', key: 'alcType', title: '访问权限', width: 110 },
  { dataIndex: 'limitFileSize', key: 'limitFileSize', title: '单文件大小上限', width: 130 },
  { dataIndex: 'features', key: 'features', title: '默认桶', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 下拉选项 → 文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 桶状态 → 文本 */
function statusText(status?: EnableStatus) {
  return optionText(statusOptions.value, status);
}

/** 访问权限 → 文本 */
function alcTypeText(alcType?: AlcType) {
  return optionText(alcTypeOptions.value, alcType);
}

/**
 * 文件大小上限（字节） → 人类可读
 * @description 后端以字节存储，0/空表示不限制，展示换算为 MB
 */
function fileSizeText(limitFileSize?: number) {
  if (limitFileSize === undefined || limitFileSize === null || limitFileSize <= 0) {
    return '不限';
  }
  return `${(limitFileSize / 1024 / 1024).toFixed(2)} MB`;
}

/** 加载桶列表 */
async function loadData() {
  const providerId = effectiveProviderId.value;
  // 嵌入模式下服务商由父组件固定，未确定时无需请求，直接展示空态
  if (props.embedded && providerId === undefined) {
    records.value = [];
    total.value = 0;
    return;
  }

  loading.value = true;
  try {
    const { alias, alcType, status } = queryForm;
    // infra-server 空字符串会触发参数校验失败，仅传有值字段
    const params: OssBucketPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (providerId) {
      params.providerId = providerId;
    }
    if (alias) {
      params.alias = alias;
    }
    if (alcType) {
      params.alcType = alcType;
    }
    if (status) {
      params.status = status;
    }

    const pageData = await getOssBucketPageApi(params);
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

/** 重置（保留当前服务商筛选） */
function handleReset() {
  queryForm.alias = undefined;
  queryForm.alcType = undefined;
  queryForm.status = undefined;
  handleSearch();
}

/** 分页变化 */
function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情抽屉 */
function openDetail(row: OssProviderBucketDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉（必须先指定所属服务商） */
function openCreate() {
  if (!effectiveProviderId.value) {
    return;
  }
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: OssProviderBucketDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情抽屉发起修改 */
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
const upsertRef = ref<InstanceType<typeof OssBucketUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

/** 新增/修改成功：关闭抽屉并刷新列表 */
function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

/**
 * 初始化服务商下拉
 * @description 嵌入模式下服务商由父组件固定，无需读取路由参数
 */
async function initProviders() {
  const providers = await getOssProviderListApi({ limitSize: 200 });
  providerOptions.value = providers ?? [];
  if (props.embedded) {
    return;
  }
  const queryProviderId = Number(route.query.providerId);
  selectedProviderId.value =
    Number.isInteger(queryProviderId) && queryProviderId > 0
      ? queryProviderId
      : providerOptions.value[0]?.id;
}

/** 独立页面模式：携 providerId 直接访问桶管理页时同步下拉选中并重新查询 */
watch(
  () => route.query.providerId,
  (value) => {
    if (props.embedded) {
      return;
    }
    const providerId = Number(value);
    if (Number.isInteger(providerId) && providerId > 0) {
      selectedProviderId.value = providerId;
      handleSearch();
    }
  },
);

onMounted(async () => {
  // 字典走 web-options 缓存，内部含内置兜底，不会抛错
  getOssBucketStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getAlcTypeOptions().then((options) => {
    alcTypeOptions.value = options;
  });
  getOssProviderTypeOptions().then((options) => {
    providerTypeOptions.value = options;
  });
  await initProviders();
  loadData();
});
</script>

<template>
  <!-- 独立页面模式 -->
  <Page v-if="!embedded">
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="所属服务商" name="providerId">
          <Select
            v-model:value="selectedProviderId"
            class="w-56"
            placeholder="请选择所属服务商"
            :options="providerOptions.map((item) => ({ label: providerLabel(item.id), value: item.id }))"
            @change="handleSearch"
          />
        </Form.Item>
        <Form.Item label="桶别名" name="alias">
          <Input
            v-model:value="queryForm.alias"
            allow-clear
            class="w-44"
            placeholder="请输入桶别名"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="访问权限" name="alcType">
          <Select
            v-model:value="queryForm.alcType"
            allow-clear
            class="w-36"
            placeholder="请选择权限"
            :options="alcTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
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
      <div class="mb-3 flex items-center justify-between">
        <span class="text-sm text-muted-foreground">
          当前服务商：{{ currentProviderName || '未选择' }}
        </span>
        <Button
          type="primary"
          :disabled="!effectiveProviderId"
          @click="openCreate"
        >
          新增桶
        </Button>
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
        :scroll="{ x: 1520 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'priority'">
            {{ (record as OssProviderBucketDTO).priority ?? '-' }}
          </template>
          <template v-if="column.key === 'alcType'">
            <Tag :color="record.alcType === 'PUBLIC' ? 'blue' : 'default'">
              {{ alcTypeText(record.alcType) }}
            </Tag>
          </template>
          <template v-if="column.key === 'limitFileSize'">
            {{ fileSizeText(record.limitFileSize) }}
          </template>
          <template v-if="column.key === 'features'">
            <Tag v-if="record.features?.includes('DEFAULT')" color="blue">默认桶</Tag>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime(record.modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as OssProviderBucketDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as OssProviderBucketDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>
  </Page>

  <!-- 嵌入模式：仅渲染内容，由父组件 Drawer 承载 -->
  <div v-else>
    <!-- 查询区 -->
    <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
      <Form.Item label="桶别名" name="alias">
        <Input
          v-model:value="queryForm.alias"
          allow-clear
          class="w-44"
          placeholder="请输入桶别名"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="访问权限" name="alcType">
        <Select
          v-model:value="queryForm.alcType"
          allow-clear
          class="w-36"
          placeholder="请选择权限"
          :options="alcTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-36"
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

    <!-- 表头新增（服务商由父级固定，查询/新增/编辑均锁定当前服务商） -->
    <div class="mb-3 flex items-center justify-between">
      <span class="text-sm text-muted-foreground">
        当前服务商：{{ currentProviderName }} · 共 {{ total }} 个桶
      </span>
      <Space>
        <Button
          size="small"
          type="primary"
          :disabled="!effectiveProviderId"
          @click="openCreate"
        >
          新增桶
        </Button>
        <Button size="small" @click="loadData">刷新</Button>
      </Space>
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
      :scroll="{ x: 1520 }"
      row-key="id"
      size="small"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'priority'">
          {{ (record as OssProviderBucketDTO).priority ?? '-' }}
        </template>
        <template v-if="column.key === 'alcType'">
          <Tag :color="record.alcType === 'PUBLIC' ? 'blue' : 'default'">
            {{ alcTypeText(record.alcType) }}
          </Tag>
        </template>
        <template v-if="column.key === 'limitFileSize'">
          {{ fileSizeText(record.limitFileSize) }}
        </template>
        <template v-if="column.key === 'features'">
          <Tag v-if="record.features?.includes('DEFAULT')" color="blue">默认桶</Tag>
          <span v-else>-</span>
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
            {{ statusText(record.status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'createTime'">
          {{ formatDateTime(record.createTime) }}
        </template>
        <template v-if="column.key === 'modifyTime'">
          {{ formatDateTime(record.modifyTime) }}
        </template>
        <template v-if="column.key === 'operation'">
          <Space>
            <Button size="small" type="link" @click="openDetail(record as OssProviderBucketDTO)">
              详情
            </Button>
            <Button size="small" type="link" @click="openEdit(record as OssProviderBucketDTO)">
              修改
            </Button>
          </Space>
        </template>
      </template>
    </Table>
  </div>

  <!-- 详情抽屉 -->
  <Drawer
    v-model:open="detailOpen"
    placement="right"
    title="桶详情"
    width="720px"
  >
    <OssBucketDetail :id="detailId" :provider-name="currentProviderName" />
    <template #footer>
      <Space>
        <Button @click="detailOpen = false">关闭</Button>
        <Button type="primary" @click="goEditFromDetail">修改</Button>
      </Space>
    </template>
  </Drawer>

  <!-- 新增/修改抽屉（v-if 重建保证每次打开重置表单，避免残留上一次内容） -->
  <Drawer
    v-model:open="upsertOpen"
    placement="right"
    :title="upsertId === undefined ? '新增桶' : '修改桶'"
    width="640px"
  >
    <OssBucketUpsert
      v-if="upsertOpen"
      ref="upsertRef"
      :id="upsertId"
      :embedded="embedded"
      :provider-id="effectiveProviderId"
      :provider-name="currentProviderName"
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
</template>
