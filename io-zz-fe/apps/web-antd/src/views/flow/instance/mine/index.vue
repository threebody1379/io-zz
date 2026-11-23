<script setup lang="ts">
/**
 * 我的申请页
 * @description 展示当前登录用户发起的流程实例（applicantPersonId = 当前用户），
 * 支持按标题/状态查询、查看详情（表单内容 + 审批流水）、撤销审批中的申请。
 */
import type { TableColumnsType } from 'ant-design-vue';

import type {
  InstanceDTO,
  InstancePageQuery,
  InstanceStatus,
  InstanceTaskDTO,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';
import { useUserStore } from '@vben/stores';

import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  cancelInstanceApi,
  getInstancePageApi,
  getInstanceStatusOptions,
  getPersonPageApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import InstanceDetail from './detail.vue';

const userStore = useUserStore();

/** 当前登录用户ID（申请列表按发起人过滤） */
const currentPersonId = computed(() => Number(userStore.userInfo?.personId ?? 0));

/** 查询表单 */
const queryForm = reactive<{
  status?: InstanceStatus;
  titleLike?: string;
}>({
  status: undefined,
  titleLike: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<InstanceDTO[]>([]);
const total = ref(0);

/** 状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);

/** 审批人ID → 姓名（当前审批列按待办任务批量反查） */
const assigneePersonNameMap = ref<Map<number, string>>(new Map());

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '申请单号', width: 180 },
  {
    dataIndex: 'title',
    key: 'title',
    title: '申请标题',
    width: 220,
    ellipsis: true,
  },
  { dataIndex: 'templateName', key: 'templateName', title: '所属流程', width: 160 },
  { dataIndex: 'pending', key: 'pending', title: '当前审批', width: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'startTime', key: 'startTime', title: '发起时间', width: 180 },
  { dataIndex: 'endTime', key: 'endTime', title: '结束时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 120,
  },
];

/** 状态 → 文本 */
function statusText(status?: InstanceStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 状态 → 标签色 */
function statusColor(status?: InstanceStatus) {
  if (status === 'APPROVED') {
    return 'success';
  }
  if (status === 'REJECTED') {
    return 'error';
  }
  if (status === 'CANCELLED') {
    return 'default';
  }
  return 'processing';
}

/** 当前审批：取待办任务的审批人姓名（公共待办显示“公共待办”） */
function pendingText(record: InstanceDTO) {
  const pending = (record.tasks ?? []).filter(
    (task) => task.status === 'PENDING',
  );
  if (pending.length === 0) {
    return '-';
  }
  return pending
    .map((task) =>
      task.assigneePersonId
        ? (assigneePersonNameMap.value.get(task.assigneePersonId) ?? `#${task.assigneePersonId}`)
        : '公共待办',
    )
    .join('、');
}

/** 批量反查当前审批人姓名（失败回退展示 ID） */
async function loadAssigneePersonNames(list: InstanceDTO[]) {
  const assigneePersonIds = [
    ...new Set(
      list
        .flatMap((record) => record.tasks ?? [])
        .filter((task: InstanceTaskDTO) => task.status === 'PENDING')
        .map((task) => task.assigneePersonId)
        .filter((id): id is number => typeof id === 'number'),
    ),
  ];
  const missing = assigneePersonIds.filter((id) => !assigneePersonNameMap.value.has(id));
  if (missing.length === 0) {
    return;
  }
  try {
    const pageData = await getPersonPageApi({ ids: missing, page: 1, pageSize: 100 });
    (pageData.records ?? []).forEach((user) =>
      assigneePersonNameMap.value.set(user.id, user.name),
    );
  } catch {
    // 名称反查失败不阻塞列表展示
  }
}

/** 加载我的申请 */
async function loadData() {
  if (currentPersonId.value <= 0) {
    records.value = [];
    total.value = 0;
    return;
  }
  loading.value = true;
  try {
    const { status, titleLike } = queryForm;
    // flow-server 空字符串会触发参数校验失败，仅传有值字段
    const params: InstancePageQuery = {
      applicantPersonId: currentPersonId.value,
      // 列表需要审批流水以展示「当前审批」
      needTasks: true,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (status) {
      params.status = status;
    }
    if (titleLike) {
      params.titleLike = titleLike;
    }

    const pageData = await getInstancePageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
    await loadAssigneePersonNames(records.value);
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
  queryForm.titleLike = undefined;
  handleSearch();
}

/** 分页变化 */
function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情抽屉 */
function openDetail(row: InstanceDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 撤销申请（仅发起人本人、审批中） */
async function handleCancel(row: InstanceDTO) {
  try {
    await cancelInstanceApi(row.id);
    message.success('已撤销');
    loadData();
  } catch {
    // 错误提示由请求层统一处理
  }
}

onMounted(async () => {
  // 状态字典走 web-options 缓存，含内置兜底，不会抛错
  statusOptions.value = await getInstanceStatusOptions();
  await loadData();
});
</script>

<template>
  <Page>
    <!-- 查询区 -->
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="申请标题" name="titleLike">
        <Input
          v-model:value="queryForm.titleLike"
          allow-clear
          class="w-56"
          placeholder="请输入申请标题"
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
    </QueryCard>

    <!-- 数据表格 -->
    <TableCard>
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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as InstanceDTO).status)">
              {{ statusText((record as InstanceDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'startTime'">
            {{ formatDateTime((record as InstanceDTO).startTime) }}
          </template>
          <template v-if="column.key === 'endTime'">
            {{ formatDateTime((record as InstanceDTO).endTime) }}
          </template>
          <template v-if="column.key === 'pending'">
            {{ pendingText(record as InstanceDTO) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as InstanceDTO)"
              >
                详情
              </Button>
              <Popconfirm
                v-if="(record as InstanceDTO).status === 'RUNNING'"
                cancel-text="取消"
                ok-text="撤销"
                title="撤销后流程将终止，是否继续？"
                @confirm="handleCancel(record as InstanceDTO)"
              >
                <Button size="small" type="link">撤销</Button>
              </Popconfirm>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="申请详情"
      width="860px"
    >
      <InstanceDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
