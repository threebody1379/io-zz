<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  RegionDTO,
  RegionPageQuery,
  RegionStatus,
  RegionTreeNodeDTO,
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
  getRegionPageApi,
  getRegionStatusOptions,
  getRegionTreeApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import RegionDetail from './detail.vue';
import RegionUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: RegionStatus;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<RegionDTO[]>([]);
const total = ref(0);

/** 状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);

/** 父级 ID → 名称映射（来自 tree），用于表格展示父级名称 */
const parentNameMap = ref<Record<number, string>>({});

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的区域 ID，undefined 表示新增 */
const upsertId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '区域编码', width: 140 },
  { dataIndex: 'name', key: 'name', title: '区域名称', width: 160 },
  { dataIndex: 'parentId', key: 'parentId', title: '父级', width: 160 },
  { dataIndex: 'level', key: 'level', title: '层级', width: 80 },
  { dataIndex: 'lng', key: 'lng', title: '经度', width: 110 },
  { dataIndex: 'lat', key: 'lat', title: '纬度', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 160 },
];

/** 下拉选项 → 文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 状态 → 文本 */
function statusText(status?: RegionStatus) {
  return optionText(statusOptions.value, status);
}

/** 父级 → 文本 */
function parentText(parentId?: number) {
  if (parentId === undefined || parentId === null || parentId === 0) {
    return '-';
  }
  return parentNameMap.value[parentId] ?? parentId;
}

/** 加载树，构建父级名称映射 */
async function loadTree() {
  try {
    const tree = await getRegionTreeApi({});
    const map: Record<number, string> = {};
    const walk = (nodes?: RegionTreeNodeDTO[]) => {
      (nodes ?? []).forEach((node) => {
        if (node.id !== undefined) {
          map[node.id] = node.name ?? String(node.id);
        }
        walk(node.children);
      });
    };
    walk(tree);
    parentNameMap.value = map;
  } catch {
    // 树加载失败不影响列表展示
  }
}

/** 加载区域列表 */
async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, status } = queryForm;
    // infra-server 空字符串会触发参数校验失败，仅传有值字段
    const params: RegionPageQuery = {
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

    const pageData = await getRegionPageApi(params);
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
  queryForm.nameLike = undefined;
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
function openDetail(row: RegionDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: RegionDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情抽屉发起修改 */
function openEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof RegionUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
  loadTree();
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadData();
  loadTree();
  // 字典走 web-options 缓存，内部含内置兜底，不会抛错
  getRegionStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="区域名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="模糊匹配"
          />
        </Form.Item>
        <Form.Item label="区域编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="精确匹配"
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
        <Button type="primary" @click="openCreate">新增行政区划</Button>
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
          <template v-if="column.key === 'parentId'">
            {{ parentText(record.parentId) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as RegionDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as RegionDTO)">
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
      title="行政区划详情"
      width="720px"
    >
      <RegionDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="openEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改抽屉（v-if 重建保证每次打开重置表单，避免残留上一次内容） -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增行政区划' : '修改行政区划'"
      width="520px"
    >
      <RegionUpsert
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
  </Page>
</template>
