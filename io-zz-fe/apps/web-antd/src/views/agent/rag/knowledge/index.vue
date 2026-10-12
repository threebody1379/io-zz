<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  KnowledgeDataSourceDTO,
  KnowledgeDTO,
  KnowledgePageQuery,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Form, Input, Menu, Select, Space, Table, Tag } from 'ant-design-vue';

import { getKnowledgeDataSourceListApi, getKnowledgePageApi, getKnowledgeStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import CollectionListDrawer from '../components/CollectionListDrawer.vue';
import DocumentListDrawer from '../components/DocumentListDrawer.vue';
import KnowledgeDetail from './detail.vue';
import KnowledgeRecallTest from './recall-test.vue';
import KnowledgeUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<KnowledgeDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
/** 数据源 ID → 名称（用于关联展示） */
const dataSourceMap = ref<Map<number, string>>(new Map());

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

/** 数据集（集合）列表抽屉 */
const datasetOpen = ref(false);
const datasetKnowledgeId = ref<number>();

/** 知识文档列表抽屉 */
const documentOpen = ref(false);
const documentKnowledgeId = ref<number>();

/** 知识库召回测试抽屉 */
const recallTestOpen = ref(false);
const recallKnowledgeId = ref<number>();

/** 以抽屉形式打开知识库召回测试（带入当前行知识库 id） */
function openRecallTest(row?: KnowledgeDTO) {
  recallKnowledgeId.value = row?.id;
  recallTestOpen.value = true;
}

/** 状态文案（ENABLE/DISABLE → 启用/禁用） */
function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 数据源名称反查 */
function dataSourceName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return dataSourceMap.value.get(id) ?? `（${id}）`;
}

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '知识库名称', width: 200, ellipsis: true },
  { dataIndex: 'code', key: 'code', title: '知识库编码', width: 180, ellipsis: true },
  { dataIndex: 'knowledgeDataSourceId', key: 'knowledgeDataSourceId', title: '数据源', width: 200 },
  { dataIndex: 'tags', key: 'tags', title: '标签', width: 180 },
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
    const { code, nameLike, status } = queryForm;
    const params: KnowledgePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getKnowledgePageApi(params);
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
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: KnowledgeDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openEdit(row: KnowledgeDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 查看当前行知识库的数据集（集合）列表 */
function openDataset(row: KnowledgeDTO) {
  datasetKnowledgeId.value = row.id;
  datasetOpen.value = true;
}

/** 查看当前行知识库下的文档列表 */
function openDocument(row: KnowledgeDTO) {
  documentKnowledgeId.value = row.id;
  documentOpen.value = true;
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

const upsertRef = ref<InstanceType<typeof KnowledgeUpsert>>();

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
  getKnowledgeStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getKnowledgeDataSourceListApi().then((list) => {
    dataSourceMap.value = new Map<number, string>(
      list.map((item: KnowledgeDataSourceDTO) => [item.id, item.name ?? '']),
    );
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
            placeholder="知识库名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="知识库编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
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

      <!-- 表头操作 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate()">新增知识库</Button>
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
        :scroll="{ x: 1240 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'knowledgeDataSourceId'">
            {{ dataSourceName((record as KnowledgeDTO).knowledgeDataSourceId) }}
          </template>
          <template v-if="column.key === 'tags'">
            <span v-if="(record as KnowledgeDTO).tags?.length" class="flex flex-wrap gap-1">
              <Tag v-for="tag in (record as KnowledgeDTO).tags" :key="tag" :bordered="false">
                {{ tag }}
              </Tag>
            </span>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as KnowledgeDTO).status === 'ENABLE' ? 'success' : 'default'">
              {{ statusText((record as KnowledgeDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as KnowledgeDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as KnowledgeDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as KnowledgeDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as KnowledgeDTO)">
                      修改
                    </Menu.Item>
                    <Menu.Item key="dataset" @click="openDataset(record as KnowledgeDTO)">
                      查看数据集
                    </Menu.Item>
                    <Menu.Item key="document" @click="openDocument(record as KnowledgeDTO)">
                      查看文档
                    </Menu.Item>
                    <Menu.Item key="recall" @click="openRecallTest(record as KnowledgeDTO)">
                      召回测试
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="知识库详情" width="720px">
      <KnowledgeDetail v-if="detailOpen" :id="detailId!" />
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
      :title="upsertId === undefined ? '新增知识库' : '修改知识库'"
      width="520px"
    >
      <KnowledgeUpsert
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

    <!-- 数据集（集合）列表抽屉 -->
    <CollectionListDrawer v-model:open="datasetOpen" :knowledge-id="datasetKnowledgeId" />

    <!-- 知识文档列表抽屉 -->
    <DocumentListDrawer v-model:open="documentOpen" :knowledge-id="documentKnowledgeId" />

    <!-- 知识库召回测试抽屉 -->
    <Drawer v-model:open="recallTestOpen" placement="right" title="知识库召回测试" width="960px">
      <KnowledgeRecallTest v-if="recallTestOpen" :knowledge-id="recallKnowledgeId" />
      <template #footer>
        <Button @click="recallTestOpen = false">关闭</Button>
      </template>
    </Drawer>
  </Page>
</template>
