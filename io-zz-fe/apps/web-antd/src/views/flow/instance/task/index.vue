<script setup lang="ts">
/**
 * 待办审批页
 * @description 展示当前登录用户的待办 / 已办审批任务（mine=true + assigneeId=当前用户：
 * 指定给我的 + 公共待办），打开详情可查看申请信息、表单内容与审批流水，并进行同意 / 驳回。
 */
import type { TableColumnsType } from 'ant-design-vue';

import type {
  InstanceTaskDTO,
  InstanceTaskPageQuery,
  InstanceTaskStatus,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';
import { useUserStore } from '@vben/stores';

import { Button, Drawer, Space, Table, Tabs, Tag } from 'ant-design-vue';

import { getInstanceTaskPageApi } from '#/api';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import InstanceTaskDetail from './detail.vue';

const userStore = useUserStore();

/** 当前登录用户ID（待办列表按审批人过滤） */
const currentUserId = computed(() => Number(userStore.userInfo?.userId ?? 0));

/** 页签：待办 / 已办 */
const activeTab = ref<InstanceTaskStatus>('PENDING');

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<InstanceTaskDTO[]>([]);
const total = ref(0);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  {
    dataIndex: 'instanceTitle',
    key: 'instanceTitle',
    title: '申请标题',
    width: 220,
    ellipsis: true,
  },
  {
    dataIndex: 'templateName',
    key: 'templateName',
    title: '所属流程',
    width: 150,
  },
  { dataIndex: 'nodeName', key: 'nodeName', title: '审批节点', width: 140 },
  { dataIndex: 'applicantName', key: 'applicantName', title: '申请人', width: 110 },
  { dataIndex: 'startTime', key: 'startTime', title: '提交时间', width: 180 },
  { dataIndex: 'dealTime', key: 'dealTime', title: '办理时间', width: 180 },
  { dataIndex: 'action', key: 'action', title: '办理结果', width: 100 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 100,
  },
];

/** 办理结果 → 标签 */
function actionTag(action?: InstanceTaskDTO['action']) {
  if (action === 'APPROVED') {
    return { color: 'success', text: '同意' };
  }
  if (action === 'REJECTED') {
    return { color: 'error', text: '驳回' };
  }
  return null;
}

/** 加载待办 / 已办 */
async function loadData() {
  if (currentUserId.value <= 0) {
    records.value = [];
    total.value = 0;
    return;
  }
  loading.value = true;
  try {
    const params: InstanceTaskPageQuery = {
      // needInstance=true 返回申请单摘要（标题 / 流程 / 申请人）
      needInstance: true,
      page: pager.current,
      pageSize: pager.pageSize,
      // “我的”：指定给我 + 公共待办（未指定审批人）
      mine: true,
      assigneeId: currentUserId.value,
      status: activeTab.value,
    };
    const pageData = await getInstanceTaskPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

/** 切换页签重置分页并重新加载 */
watch(activeTab, () => {
  pager.current = 1;
  loadData();
});

/** 分页变化 */
function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开审批详情抽屉 */
function openDetail(row: InstanceTaskDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 办理成功：关闭抽屉并刷新列表 */
function handleApproveSuccess() {
  detailOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
});
</script>

<template>
  <Page>
    <TableCard>
      <!-- 待办 / 已办页签 -->
      <Tabs v-model:active-key="activeTab">
        <Tabs.TabPane key="PENDING" tab="待办" />
        <Tabs.TabPane key="DONE" tab="已办" />
      </Tabs>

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
        :scroll="{ x: 1200 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'instanceTitle'">
            {{ (record as InstanceTaskDTO).instance?.title || '-' }}
          </template>
          <template v-if="column.key === 'templateName'">
            {{ (record as InstanceTaskDTO).instance?.templateName || '-' }}
          </template>
          <template v-if="column.key === 'applicantName'">
            {{ (record as InstanceTaskDTO).instance?.applicantName || '-' }}
          </template>
          <template v-if="column.key === 'startTime'">
            {{ formatDateTime((record as InstanceTaskDTO).instance?.startTime) }}
          </template>
          <template v-if="column.key === 'dealTime'">
            {{ formatDateTime((record as InstanceTaskDTO).dealTime) }}
          </template>
          <template v-if="column.key === 'action'">
            <Tag v-if="actionTag((record as InstanceTaskDTO).action)" :color="actionTag((record as InstanceTaskDTO).action)?.color">
              {{ actionTag((record as InstanceTaskDTO).action)?.text }}
            </Tag>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as InstanceTaskDTO)"
              >
                {{ activeTab === 'PENDING' ? '审批' : '详情' }}
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 审批详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      destroy-on-close
      placement="right"
      title="审批详情"
      width="860px"
    >
      <InstanceTaskDetail v-if="detailOpen" :id="detailId" @success="handleApproveSuccess" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
