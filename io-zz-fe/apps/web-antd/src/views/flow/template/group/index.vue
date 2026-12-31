<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, WorkGroupDTO, WorkGroupPageQuery } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getWorkGroupPageApi,
  getWorkGroupStatusOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WorkGroupDetail from './detail.vue';
import WorkGroupUpsert from './upsert.vue';

/** 查询表单（空字段不提交） */
const queryForm = reactive<{ nameLike?: string; status?: EnableStatus }>({
  nameLike: undefined,
  status: undefined,
});

const loading = ref(false);
const records = ref<WorkGroupDTO[]>([]);
const total = ref(0);
const pager = reactive({ page: 1, pageSize: 10 });

/** 状态下拉选项 */
const statusOptions = ref<{ label: string; value: string }[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
const upsertId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '工作组名称', width: 200 },
  { dataIndex: 'code', key: 'code', title: '编码', width: 160 },
  { dataIndex: 'members', key: 'members', title: '成员', width: 280 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 140,
  },
];

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.value === status)?.label ??
    status ??
    '-'
  );
}

/** 状态 → 标签色 */
function statusColor(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

/** 成员名摘要：前 3 人 + 省略数量 */
function memberSummary(row: WorkGroupDTO) {
  const names = (row.members ?? [])
    .map((member) => member.personName)
    .filter(Boolean);
  if (names.length === 0) {
    return '未配置成员';
  }
  const head = names.slice(0, 3).join('、');
  return names.length > 3 ? `${head} 等 ${names.length} 人` : head;
}

/** 加载列表（后端分页，成员一并返回用于展示） */
async function loadData() {
  loading.value = true;
  try {
    const params: WorkGroupPageQuery = {
      needMembers: true,
      page: pager.page,
      pageSize: pager.pageSize,
    };
    if (queryForm.nameLike?.trim()) {
      params.nameLike = queryForm.nameLike.trim();
    }
    if (queryForm.status) {
      params.status = queryForm.status;
    }
    const page = await getWorkGroupPageApi(params);
    records.value = page.records ?? [];
    total.value = page.total ?? 0;
  } finally {
    loading.value = false;
  }
}

/** 查询：回到第一页 */
function handleSearch() {
  pager.page = 1;
  loadData();
}

/** 重置 */
function handleReset() {
  queryForm.nameLike = undefined;
  queryForm.status = undefined;
  pager.page = 1;
  loadData();
}

/** 分页/排序变化 */
function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.page = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? pager.pageSize;
  loadData();
}

/** 打开详情抽屉 */
function openDetail(row: WorkGroupDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: WorkGroupDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 详情抽屉内发起修改（先关闭详情，避免抽屉叠加） */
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
const upsertRef = ref<InstanceType<typeof WorkGroupUpsert>>();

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

onMounted(async () => {
  const options = await getWorkGroupStatusOptions();
  statusOptions.value = options.map((item) => ({
    label: item.name,
    value: item.code,
  }));
  await loadData();
});
</script>

<template>
  <Page>
    <!-- 查询区 -->
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        工作组用于流程设计器的审批人规则「工作组」：设计态只选组，运行期按组成员展开为候选人。
      </template>
      <Form.Item label="工作组名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-56"
          placeholder="请输入工作组名称"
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

    <!-- 列表（后端分页） -->
    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增工作组</Button>
      </template>
      <template #extra>共 {{ total }} 个工作组</template>

      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="{
          current: pager.page,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        :scroll="{ x: 900 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'members'">
            {{ memberSummary(record as WorkGroupDTO) }}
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
                @click="openDetail(record as WorkGroupDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as WorkGroupDTO)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="工作组详情"
      width="620px"
    >
      <WorkGroupDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增工作组' : '修改工作组'"
      width="560px"
    >
      <WorkGroupUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">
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
