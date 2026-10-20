<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  CategoryTreeNode,
  TemplateDTO,
  TemplatePageQuery,
  TemplateStatus,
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
  TreeSelect,
} from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getCategoryTreeApi,
  getFormListApi,
  getTemplatePageApi,
  getTemplateStatusOptions,
} from '#/api';

import TemplateDesign from './design/index.vue';
import TemplateDetail from './detail.vue';
import TemplateUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  categoryId?: number;
  code?: string;
  nameLike?: string;
  status?: TemplateStatus;
}>({
  categoryId: undefined,
  code: undefined,
  nameLike: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<TemplateDTO[]>([]);
const total = ref(0);

/** 状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);

/** 分类树（查询下拉 + 名称反查） */
const categoryTree = ref<CategoryTreeNode[]>([]);
const categoryLoading = ref(false);

/** 分类ID → 名称（树一次性全量加载后建 Map 反查） */
const categoryNameMap = ref<Map<number, string>>(new Map());

/** 表单ID → 名称（按当前页关联的 formId 批量反查） */
const formNameMap = ref<Map<number, string>>(new Map());

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的流程 ID，undefined 表示新增 */
const upsertId = ref<number>();

/** ---------- 流程设计抽屉 ---------- */
const designOpen = ref(false);
/** 待设计的流程 ID */
const designId = ref<number>();
/** 设计器实例：抽屉底栏按钮通过它提交 */
const designRef = ref<InstanceType<typeof TemplateDesign>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '流程名称', minWidth: 160 },
  { dataIndex: 'code', key: 'code', title: '流程编码', width: 160 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '所属分类', width: 140 },
  { dataIndex: 'formId', key: 'formId', title: '关联表单', width: 140 },
  { dataIndex: 'bpmnXml', key: 'bpmnXml', title: '设计', width: 100 },
  { dataIndex: 'version', key: 'version', title: '版本', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 140,
  },
];

/** 流程状态 → 文本 */
function statusText(status?: TemplateStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 流程状态 → 标签色 */
function statusColor(status?: TemplateStatus) {
  if (status === 'ENABLED') {
    return 'success';
  }
  if (status === 'DISABLED') {
    return 'error';
  }
  return 'default';
}

/** 分类ID → 分类名称（查不到回退 -） */
function categoryName(categoryId?: number) {
  if (!categoryId) {
    return '-';
  }
  return categoryNameMap.value.get(categoryId) ?? '-';
}

/** 表单ID → 表单名称（未关联或查不到回退 -） */
function formName(formId?: null | number) {
  if (!formId) {
    return '-';
  }
  return formNameMap.value.get(formId) ?? '-';
}

/** 加载全量分类树（查询下拉候选 + 名称反查） */
async function loadCategoryTree() {
  categoryLoading.value = true;
  try {
    categoryTree.value = await getCategoryTreeApi({ limitSize: 1000 });
    const nameMap = new Map<number, string>();
    const walk = (nodes: CategoryTreeNode[]) => {
      nodes.forEach((node) => {
        nameMap.set(node.id, node.name);
        walk(node.children ?? []);
      });
    };
    walk(categoryTree.value);
    categoryNameMap.value = nameMap;
  } finally {
    categoryLoading.value = false;
  }
}

/** 批量反查关联表单名称（按当前页 formId 去重查询） */
async function loadFormNames(list: TemplateDTO[]) {
  const formIds = [
    ...new Set(list.map((item) => item.formId).filter((id): id is number => !!id)),
  ];
  if (formIds.length === 0) {
    return;
  }
  const missing = formIds.filter((id) => !formNameMap.value.has(id));
  if (missing.length === 0) {
    return;
  }
  try {
    const forms = await getFormListApi({ ids: missing, limitSize: 200 });
    forms.forEach((form) => formNameMap.value.set(form.id, form.name ?? '-'));
  } catch {
    // 错误提示由请求层统一处理，名称反查失败不阻塞列表展示
  }
}

/** 加载流程列表 */
async function loadData() {
  loading.value = true;
  try {
    const { categoryId, code, nameLike, status } = queryForm;
    // flow-server 空字符串会触发参数校验失败，仅传有值字段
    const params: TemplatePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (categoryId) {
      params.categoryId = categoryId;
    }
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (status) {
      params.status = status;
    }

    const pageData = await getTemplatePageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
    await loadFormNames(records.value);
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
  queryForm.categoryId = undefined;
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
function openDetail(row: TemplateDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: TemplateDTO) {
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
const upsertRef = ref<InstanceType<typeof TemplateUpsert>>();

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

/** 打开流程设计抽屉（仅面向已存在的流程） */
function openDesign(row: TemplateDTO) {
  designId.value = row.id;
  designOpen.value = true;
}

/** 底栏保存：校验与提交由设计器组件内部完成，成功后由其 emit success 关闭抽屉 */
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

onMounted(async () => {
  // 状态字典走 web-options 缓存，含内置兜底，不会抛错
  statusOptions.value = await getTemplateStatusOptions();
  await loadCategoryTree();
  await loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="流程名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-48"
            placeholder="请输入流程名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="流程编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-48"
            placeholder="请输入流程编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="流程分类" name="categoryId">
          <TreeSelect
            v-model:value="queryForm.categoryId"
            allow-clear
            class="w-56"
            :loading="categoryLoading"
            placeholder="请选择流程分类"
            :tree-data="categoryTree"
            tree-node-filter-prop="title"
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
        <Button type="primary" @click="openCreate">新增流程</Button>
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
        size="small"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'categoryId'">
            {{ categoryName((record as TemplateDTO).categoryId) }}
          </template>
          <template v-if="column.key === 'formId'">
            {{ formName((record as TemplateDTO).formId) }}
          </template>
          <template v-if="column.key === 'version'">
            {{ (record as TemplateDTO).version ?? 1 }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ (record as TemplateDTO).priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as TemplateDTO).status)">
              {{ statusText((record as TemplateDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as TemplateDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as TemplateDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'bpmnXml'">
            <Tag :color="(record as TemplateDTO).bpmnXml ? 'success' : 'default'">
              {{ (record as TemplateDTO).bpmnXml ? '已设计' : '未设计' }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as TemplateDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openDesign(record as TemplateDTO)">
                设计
              </Button>
              <Button size="small" type="link" @click="openEdit(record as TemplateDTO)">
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
      title="流程详情"
      width="720px"
    >
      <TemplateDetail :id="detailId" />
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
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增流程' : '修改流程'"
      width="680px"
    >
      <TemplateUpsert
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

    <!-- 流程设计抽屉（bpmn-js 设计器） -->
    <Drawer
      v-model:open="designOpen"
      class="flow-design-drawer"
      destroy-on-close
      placement="right"
      title="流程设计"
      width="90%"
    >
      <TemplateDesign
        v-if="designOpen"
        ref="designRef"
        :id="designId"
        @success="handleDesignSuccess"
      />
      <!-- 底栏固定：画布滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!designRef?.saving" @click="handleDesignCancel">
            取消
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
/* 流程设计抽屉：wrapper-body 纵向 flex，body 区域铺满、无 padding，让设计器占满画布 */
.flow-design-drawer :deep(.ant-drawer-content) {
  height: 100%;
}

.flow-design-drawer :deep(.ant-drawer-wrapper-body) {
  display: flex;
  flex-direction: column;
  height: 100%;
}

.flow-design-drawer :deep(.ant-drawer-body) {
  flex: 1 1 auto;
  overflow: hidden;
  padding: 0;
  position: relative;
}
</style>
