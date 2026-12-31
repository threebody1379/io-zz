<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, MdmOrgTreeNode, MdmOrgType, WebOption } from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getMdmOrgStatusOptions,
  getMdmOrgTreeApi,
  getMdmOrgTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import OrgDetail from './detail.vue';
import OrgUpsert from './upsert.vue';

const queryForm = reactive<{
  name?: string;
  orgType?: MdmOrgType;
  status?: EnableStatus;
}>({ name: undefined, orgType: undefined, status: undefined });

const loading = ref(false);
const records = ref<MdmOrgTreeNode[]>([]);
const expandedRowKeys = ref<number[]>([]);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<{ label: string; value: string }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);
const upsertOpen = ref(false);
const upsertId = ref<number>();
const presetParentId = ref<number>();
const upsertRef = ref<InstanceType<typeof OrgUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '组织名称', minWidth: 220 },
  { dataIndex: 'code', key: 'code', title: '组织编码', width: 150 },
  { dataIndex: 'orgType', key: 'orgType', title: '类型', width: 100 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 220 },
];

function collectIds(nodes: MdmOrgTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: MdmOrgTreeNode[]) => {
    list.forEach((node) => {
      ids.push(node.id);
      walk(node.children ?? []);
    });
  };
  walk(nodes);
  return ids;
}

async function loadData() {
  loading.value = true;
  try {
    records.value = await getMdmOrgTreeApi({ limitSize: 2000 });
    expandedRowKeys.value = collectIds(records.value);
  } finally {
    loading.value = false;
  }
}

/** 本地过滤：保留命中节点的祖先链 */
const filteredTree = computed<MdmOrgTreeNode[]>(() => {
  const name = queryForm.name?.trim().toLowerCase();
  const filter = (nodes: MdmOrgTreeNode[]): MdmOrgTreeNode[] => {
    const result: MdmOrgTreeNode[] = [];
    for (const node of nodes) {
      const children = node.children?.length ? filter(node.children) : undefined;
      const hit =
        (!name || (node.name ?? '').toLowerCase().includes(name)) &&
        (!queryForm.orgType || node.orgType === queryForm.orgType) &&
        (!queryForm.status || node.status === queryForm.status);
      if (hit || children?.length) {
        result.push({ ...node, children });
      }
    }
    return result;
  };
  return filter(records.value);
});

function handleSearch() {}
function handleReset() {
  queryForm.name = undefined;
  queryForm.orgType = undefined;
  queryForm.status = undefined;
}
function handleExpandedRowsChange(keys: readonly (number | string)[]) {
  expandedRowKeys.value = keys as number[];
}
function optionText(options: WebOption[], code?: string) {
  return code ? (options.find((item) => item.code === code)?.name ?? code) : '-';
}
function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : status === 'DISABLE' ? 'error' : 'default';
}
function openDetail(row: MdmOrgTreeNode) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}
function openCreate() {
  upsertId.value = undefined;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}
function openCreateChild(row: MdmOrgTreeNode) {
  upsertId.value = undefined;
  presetParentId.value = row.id;
  upsertOpen.value = true;
}
function openEdit(row: MdmOrgTreeNode) {
  upsertId.value = row.id;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}
function goEditFromDetail() {
  if (detailId.value === undefined) return;
  detailOpen.value = false;
  upsertId.value = detailId.value;
  upsertOpen.value = true;
}
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}
function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(async () => {
  const [types, statuses] = await Promise.all([
    getMdmOrgTypeOptions(),
    getMdmOrgStatusOptions(),
  ]);
  typeOptions.value = types;
  statusOptions.value = statuses.map((item) => ({ label: item.name, value: item.code }));
  await loadData();
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          组织为树形主数据，按租户隔离；上级组织创建后不可修改，岗位在组织下按需挂接。
        </span>
      </template>
      <Form.Item label="组织名称" name="name">
        <Input
          v-model:value="queryForm.name"
          allow-clear
          class="w-56"
          placeholder="请输入组织名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="类型" name="orgType">
        <Select
          v-model:value="queryForm.orgType"
          allow-clear
          class="w-40"
          placeholder="请选择类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-40"
          placeholder="请选择状态"
          :options="statusOptions"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增组织</Button>
      </template>
      <Table
        :columns="columns"
        :data-source="filteredTree"
        :expanded-row-keys="expandedRowKeys"
        :indent-size="24"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: 1100 }"
        row-key="id"
        @expanded-rows-change="handleExpandedRowsChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'orgType'">
            {{ optionText(typeOptions, record.orgType) }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ record.priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor(record.status)">
              {{ optionText(statusOptions.map((item) => ({ code: item.value, name: item.label })), record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as MdmOrgTreeNode)">详情</Button>
              <Button size="small" type="link" @click="openCreateChild(record as MdmOrgTreeNode)">新增下级</Button>
              <Button size="small" type="link" @click="openEdit(record as MdmOrgTreeNode)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" title="组织详情" width="880px">
      <OrgDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Button @click="goEditFromDetail">修改</Button>
        <Button type="primary" @click="detailOpen = false">关闭</Button>
      </template>
    </Drawer>

    <Drawer v-model:open="upsertOpen" :title="upsertId ? '修改组织' : '新增组织'" width="980px">
      <OrgUpsert
        ref="upsertRef"
        :id="upsertId"
        :preset-parent-id="presetParentId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Button @click="upsertOpen = false">取消</Button>
        <Button type="primary" :loading="upsertRef?.saving" @click="handleUpsertSave">保存</Button>
      </template>
    </Drawer>
  </Page>
</template>
