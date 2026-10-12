<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  OssProviderDTO,
  OssProviderPageQuery,
  OssProviderType,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Card,
  Drawer,
  Dropdown,
  Form,
  Menu,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getOssProviderPageApi,
  getOssProviderStatusOptions,
  getOssProviderTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import OssBucketPanel from '../bucket/index.vue';
import OssProviderDetail from './detail.vue';
import OssProviderUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  status?: EnableStatus;
  type?: OssProviderType;
}>({
  status: undefined,
  type: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<OssProviderDTO[]>([]);
const total = ref(0);

/** 服务商状态/类型下拉选项 */
const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的服务商 ID，undefined 表示新增 */
const upsertId = ref<number>();
/** 新增 Local 类型服务商成功后，顶部红色提示的可见状态 */
const localProviderTip = ref(false);

/** ---------- 桶配置侧边栏 ---------- */
const bucketOpen = ref(false);
const bucketProviderId = ref<number>();
const bucketProviderName = ref('');

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'type', key: 'type', title: '服务商类型', width: 130 },
  {
    dataIndex: 'endpoint',
    key: 'endpoint',
    title: '访问端点（endpoint）',
    width: 200,
    ellipsis: true,
  },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 90 },
  { dataIndex: 'features', key: 'features', title: '默认服务商', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 190 },
];

/** 下拉选项 → 文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 服务商状态 → 文本 */
function statusText(status?: EnableStatus) {
  return optionText(statusOptions.value, status);
}

/** 服务商类型 → 文本 */
function typeText(type?: OssProviderType) {
  return optionText(typeOptions.value, type);
}

/** 加载服务商列表 */
async function loadData() {
  loading.value = true;
  try {
    const { status, type } = queryForm;
    // infra-server 空字符串会触发参数校验失败，仅传有值字段
    const params: OssProviderPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (status) {
      params.status = status;
    }
    if (type) {
      params.type = type;
    }

    const pageData = await getOssProviderPageApi(params);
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
  queryForm.status = undefined;
  queryForm.type = undefined;
  handleSearch();
}

/** 分页变化 */
function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情抽屉 */
function openDetail(row: OssProviderDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: OssProviderDTO) {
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

/**
 * 打开桶配置侧边栏
 * @description 桶与服务商分开维护，以侧边栏承载桶管理面板并固定所属服务商
 */
function openBuckets(row: OssProviderDTO) {
  bucketProviderId.value = row.id;
  bucketProviderName.value = `${typeText(row.type)}（#${row.id}）`;
  bucketOpen.value = true;
}

/** 新增/修改成功：关闭抽屉并刷新列表 */
/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof OssProviderUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess(payload?: { isLocalCreate?: boolean }) {
  upsertOpen.value = false;
  loadData();
  // 新增 Local 类型服务商需重启服务才能正确访问，给出顶部红色提示
  if (payload?.isLocalCreate) {
    localProviderTip.value = true;
  }
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadData();
  // 字典走 web-options 缓存，内部含内置兜底，不会抛错
  getOssProviderStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getOssProviderTypeOptions().then((options) => {
    typeOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 新增 Local 类型服务商后的重启提示 -->
      <Alert
        v-if="localProviderTip"
        class="mb-4"
        closable
        show-icon
        type="error"
        message="新增 Local 类型服务商后，需要重启服务才能正确访问"
        @close="localProviderTip = false"
      />
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="服务商类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-44"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增供应商</Button>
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
          <template v-if="column.key === 'type'">
            {{ typeText(record.type) }}
          </template>
          <template v-if="column.key === 'endpoint'">
            <span :title="record.endpoint || '-'">{{ record.endpoint || '-' }}</span>
          </template>
          <template v-if="column.key === 'features'">
            <Tag v-if="record.features?.includes('DEFAULT')" color="blue">
              默认服务商
            </Tag>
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
              <Button size="small" type="link" @click="openDetail(record as OssProviderDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as OssProviderDTO)">修改</Menu.Item>
                    <Menu.Item key="buckets" @click="openBuckets(record as OssProviderDTO)">桶配置</Menu.Item>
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
      title="供应商详情"
      width="720px"
    >
      <OssProviderDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增供应商' : '修改供应商'"
      width="520px"
    >
      <OssProviderUpsert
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

    <!-- 桶配置（侧边栏）：桶管理面板固定当前服务商 -->
    <Drawer
      v-model:open="bucketOpen"
      placement="right"
      :title="`桶配置 · ${bucketProviderName}`"
      width="1120px"
    >
      <OssBucketPanel v-if="bucketOpen" embedded :provider-id="bucketProviderId" />
      <template #footer>
        <Space>
          <Button @click="bucketOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
