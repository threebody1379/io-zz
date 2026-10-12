<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { DictDTO, DictPageQuery, DictStatus, DictType, WebOption } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Form, Input, Menu, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getDictPageApi,
  getDictStatusOptions,
  getDictTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import DictDetail from './detail.vue';
import DictUpsert from './upsert.vue';
import DictValuePanel from './value-panel.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: DictStatus;
  type?: DictType;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
  type: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<DictDTO[]>([]);
const total = ref(0);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();
/** 字典项抽屉：打开的字典行 */
const valueOpen = ref(false);
const valueDict = ref<DictDTO>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '字典编码', width: 180 },
  { dataIndex: 'name', key: 'name', title: '字典名称', width: 200 },
  { dataIndex: 'type', key: 'type', title: '结构类型', width: 110 },
  { dataIndex: 'watermark', key: 'watermark', title: '取值水位', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'remark', key: 'remark', title: '备注', width: 200, ellipsis: true },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 180 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: DictType) {
  return optionText(typeOptions.value, type);
}

function typeColor(type?: DictType) {
  return type === 'TREE' ? 'blue' : 'purple';
}

function statusText(status?: DictStatus) {
  return optionText(statusOptions.value, status);
}

async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, status, type } = queryForm;
    const params: DictPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (type) {
      params.type = type;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getDictPageApi(params);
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

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: DictDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: DictDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 打开字典项维护抽屉（按字典类型 LIST/TREE 决定查询形态） */
function openValues(row: DictDTO) {
  valueDict.value = row;
  valueOpen.value = true;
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

const upsertRef = ref<InstanceType<typeof DictUpsert>>();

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
  getDictTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getDictStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="字典编码" name="code">
          <Input v-model:value="queryForm.code" allow-clear class="w-44" placeholder="字典编码" />
        </Form.Item>
        <Form.Item label="字典名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-48"
            placeholder="请输入字典名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="结构类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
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
        <Button type="primary" @click="openCreate">新增字典</Button>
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
        :scroll="{ x: 1700 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            <Tag :color="typeColor((record as DictDTO).type)">
              {{ typeText((record as DictDTO).type) }}
            </Tag>
          </template>
          <template v-if="column.key === 'watermark'">
            <span title="取值变更水位：每次其下取值变更 +1">
              {{ (record as DictDTO).watermark ?? 0 }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as DictDTO).status === 'ENABLE' ? 'success' : 'default'">
              {{ statusText((record as DictDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'remark'">
            <span :title="(record as DictDTO).remark || '-'">
              {{ (record as DictDTO).remark || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as DictDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as DictDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as DictDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as DictDTO)">修改</Menu.Item>
                    <Menu.Item key="values" @click="openValues(record as DictDTO)">字典项</Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="字典详情" width="720px">
      <DictDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增字典' : '修改字典'"
      width="560px"
    >
      <DictUpsert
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
    <!-- 字典项抽屉：LIST 平铺 / TREE 先根后按 rootId 懒加载子树 -->
    <Drawer
      v-model:open="valueOpen"
      placement="right"
      :title="`字典项 · ${valueDict?.name ?? ''}`"
      width="1000px"
    >
      <DictValuePanel
        v-if="valueOpen && valueDict"
        :code="valueDict.code"
        :dict-id="valueDict.id"
        :name="valueDict.name"
        :type="valueDict.type ?? 'LIST'"
        @value-changed="loadData"
      />
    </Drawer>
  </Page>
</template>
