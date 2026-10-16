<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  FormDTO,
  FormPageQuery,
  FormStatus,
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

import { formatDateTime } from '#/utils/time';

import FlowFormDesign from './design.vue';
import FlowFormDetail from './detail.vue';
import FlowFormUpsert from './upsert.vue';

import { getFormPageApi, getFormStatusOptions } from '#/api';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  name?: string;
  status?: FormStatus;
}>({
  code: undefined,
  name: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<FormDTO[]>([]);
const total = ref(0);

/** 表单状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的表单 ID，undefined 表示新增 */
const upsertId = ref<number>();

/** ---------- 表单设计抽屉 ---------- */
const designOpen = ref(false);
/** 待设计的表单 ID */
const designId = ref<number>();
const designRef = ref<InstanceType<typeof FlowFormDesign>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '表单编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '表单名称', minWidth: 160 },
  { dataIndex: 'description', key: 'description', title: '说明', minWidth: 160 },
  { dataIndex: 'version', key: 'version', title: '版本', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 160 },
];

/** 表单状态 → 文本 */
function statusText(status?: FormStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 表单状态 → 标签色 */
function statusColor(status?: FormStatus) {
  if (status === 'ENABLED') {
    return 'success';
  }
  if (status === 'DISABLED') {
    return 'error';
  }
  return 'default';
}

/** 加载表单列表 */
async function loadData() {
  loading.value = true;
  try {
    const { code, name, status } = queryForm;
    // flow-server 空字符串会触发参数校验失败，仅传有值字段
    const params: FormPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) {
      params.code = code;
    }
    if (name) {
      params.name = name;
    }
    if (status) {
      params.status = status;
    }

    const pageData = await getFormPageApi(params);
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
  queryForm.code = undefined;
  queryForm.name = undefined;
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
function openDetail(row: FormDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: FormDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 打开表单设计抽屉 */
function openDesign(row: FormDTO) {
  designId.value = row.id;
  designOpen.value = true;
}

/** 设计保存：由设计组件内部完成后 emit success 关闭抽屉 */
async function handleDesignSave() {
  await designRef.value?.submit();
}

function handleDesignSuccess() {
  designOpen.value = false;
  loadData();
}

/** 取消：仅关闭设计抽屉 */
function handleDesignCancel() {
  designOpen.value = false;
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
const upsertRef = ref<InstanceType<typeof FlowFormUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadData();
  // 状态字典走 web-options 缓存，含内置兜底，不会抛错
  getFormStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="表单编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-48"
            placeholder="请输入表单编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="表单名称" name="name">
          <Input
            v-model:value="queryForm.name"
            allow-clear
            class="w-48"
            placeholder="请输入表单名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="
              statusOptions.map((item) => ({ label: item.name, value: item.code }))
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
        <Button type="primary" @click="openCreate">新增表单</Button>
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
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as FormDTO).status)">
              {{ statusText((record as FormDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as FormDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as FormDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as FormDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openDesign(record as FormDTO)">
                设计
              </Button>
              <Button size="small" type="link" @click="openEdit(record as FormDTO)">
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
      title="表单详情"
      width="720px"
    >
      <FlowFormDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增表单' : '修改表单'"
      width="960px"
    >
      <FlowFormUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">
            取消
          </Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 表单设计抽屉 -->
    <Drawer
      v-model:open="designOpen"
      class="form-design-drawer"
      placement="right"
      title="表单设计"
      width="90%"
    >
      <FlowFormDesign
        v-if="designOpen"
        ref="designRef"
        :id="designId"
        @success="handleDesignSuccess"
      />
      <!-- 底栏固定：设计器内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!designRef?.saving" @click="handleDesignCancel">
            关闭
          </Button>
          <Button :loading="!!designRef?.saving" type="primary" @click="handleDesignSave">
            保存设计
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>

<style scoped>
/* 表单设计抽屉：wrapper-body 纵向 flex，body 区域铺满、无 padding，让 FcDesigner 占满整个画布 */
.form-design-drawer :deep(.ant-drawer-content) {
  height: 100%;
}

.form-design-drawer :deep(.ant-drawer-wrapper-body) {
  display: flex;
  flex-direction: column;
  height: 100%;
}

.form-design-drawer :deep(.ant-drawer-body) {
  flex: 1 1 auto;
  padding: 0;
  overflow: hidden;
  position: relative;
}
</style>
