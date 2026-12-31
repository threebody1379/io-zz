<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, WebOption } from '#/api/member';
import type { MemberCategoryTreeNode } from '#/api/member';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getMemberCategoryStatusOptions,
  getMemberCategoryTreeApi,
} from '#/api/member';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import MemberCategoryDetail from './detail.vue';
import MemberCategoryUpsert from './upsert.vue';

/** 查询表单（本地过滤：分类量不大，树一次性全量加载） */
const queryForm = reactive<{
  name?: string;
  status?: EnableStatus;
}>({
  name: undefined,
  status: undefined,
});

const loading = ref(false);
const records = ref<MemberCategoryTreeNode[]>([]);
const expandedRowKeys = ref<number[]>([]);
const statusOptions = ref<{ label: string; value: string }[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const presetParentId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberCategoryUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '分类名称', minWidth: 240 },
  { dataIndex: 'code', key: 'code', title: '分类编码', width: 180 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 220 },
];

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.value === status)?.label ?? status ?? '-';
}

function statusColor(status?: EnableStatus) {
  if (status === 'ENABLE') return 'success';
  if (status === 'DISABLE') return 'error';
  return 'default';
}

function collectIds(nodes: MemberCategoryTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: MemberCategoryTreeNode[]) => {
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
    records.value = await getMemberCategoryTreeApi({ limitSize: 2000 });
    expandedRowKeys.value = collectIds(records.value);
  } finally {
    loading.value = false;
  }
}

/** 本地过滤（名称模糊 + 状态精确，保留含命中子节点的父节点） */
const filteredTreeData = computed<MemberCategoryTreeNode[]>(() => {
  const nameLike = queryForm.name?.trim().toLowerCase();
  const status = queryForm.status;
  const filter = (nodes: MemberCategoryTreeNode[]): MemberCategoryTreeNode[] => {
    const result: MemberCategoryTreeNode[] = [];
    for (const node of nodes) {
      const children = node.children?.length ? filter(node.children) : undefined;
      const matchName = !nameLike || (node.name ?? '').toLowerCase().includes(nameLike);
      const matchStatus = !status || node.status === status;
      if ((matchName && matchStatus) || (children && children.length > 0)) {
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
  queryForm.status = undefined;
}

function handleExpandedRowsChange(keys: readonly (number | string)[]) {
  expandedRowKeys.value = keys as number[];
}

function openDetail(row: MemberCategoryTreeNode) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}

function openCreateChild(row: MemberCategoryTreeNode) {
  upsertId.value = undefined;
  presetParentId.value = row.id;
  upsertOpen.value = true;
}

function openEdit(row: MemberCategoryTreeNode) {
  upsertId.value = row.id;
  presetParentId.value = undefined;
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

onMounted(async () => {
  const options: WebOption[] = await getMemberCategoryStatusOptions();
  statusOptions.value = options.map((item) => ({ label: item.name, value: item.code }));
  await loadData();
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          会员分类为树形基础数据；上级分类创建后不可修改，存在启用会员的分类不能禁用。
        </span>
      </template>
      <Form.Item label="分类名称" name="name">
        <Input
          v-model:value="queryForm.name"
          allow-clear
          class="w-56"
          placeholder="请输入分类名称"
          @press-enter="handleSearch"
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
        <Button type="primary" @click="openCreate">新增分类</Button>
      </template>

      <Table
        :columns="columns"
        :data-source="filteredTreeData"
        :expanded-row-keys="expandedRowKeys"
        :loading="loading"
        :pagination="false"
        row-key="id"
        @expanded-rows-change="handleExpandedRowsChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ record.priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor(record.status)">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as MemberCategoryTreeNode)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openCreateChild(record as MemberCategoryTreeNode)"
              >
                新增下级
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as MemberCategoryTreeNode)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="会员分类详情" width="680px">
      <MemberCategoryDetail :key="detailKey" :id="detailId" />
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
      :title="
        upsertId === undefined
          ? presetParentId === undefined
            ? '新增分类'
            : '新增下级分类'
          : '修改分类'
      "
      width="640px"
    >
      <MemberCategoryUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :preset-parent-id="presetParentId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
