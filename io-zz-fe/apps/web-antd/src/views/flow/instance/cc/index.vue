<script setup lang="ts">
/**
 * 抄送我的页
 * @description 展示抄送给当前登录用户的流程实例（ccUserId = 当前用户），
 * 抄送记录由服务端在流程流经抄送节点后自动生成；支持按申请标题/状态查询并查看申请详情。
 */
import type { TableColumnsType } from 'ant-design-vue';

import type {
  InstanceCcDTO,
  InstanceCcPageQuery,
  InstanceDTO,
  InstanceStatus,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';
import { useUserStore } from '@vben/stores';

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
  getInstanceCcPageApi,
  getInstanceStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import InstanceDetail from './detail.vue';

const userStore = useUserStore();

/** 当前登录用户ID（抄送列表按抄送人过滤） */
const currentUserId = computed(() => Number(userStore.userInfo?.userId ?? 0));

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
const records = ref<InstanceCcDTO[]>([]);
const total = ref(0);

/** 状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '申请单号', width: 180 },
  { dataIndex: 'title', key: 'title', title: '申请标题', minWidth: 180 },
  { dataIndex: 'templateName', key: 'templateName', title: '所属流程', width: 150 },
  { dataIndex: 'applicantName', key: 'applicantName', title: '发起人', width: 110 },
  { dataIndex: 'nodeName', key: 'nodeName', title: '抄送节点', width: 140 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'startTime', key: 'startTime', title: '发起时间', width: 180 },
  { dataIndex: 'createTime', key: 'createTime', title: '抄送时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 90,
  },
];

/** 抄送记录 → 所属申请单（needInstance=true 时返回） */
function instanceOf(record: InstanceCcDTO): InstanceDTO | undefined {
  return record.instance;
}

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

/** 加载抄送我的 */
async function loadData() {
  if (currentUserId.value <= 0) {
    records.value = [];
    total.value = 0;
    return;
  }
  loading.value = true;
  try {
    const { status, titleLike } = queryForm;
    // flow-server 空字符串会触发参数校验失败，仅传有值字段
    const params: InstanceCcPageQuery = {
      ccUserId: currentUserId.value,
      // 列表需要申请单摘要（标题 / 流程 / 发起人 / 状态）
      needInstance: true,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (status) {
      params.status = status;
    }
    if (titleLike) {
      params.titleLike = titleLike;
    }

    const pageData = await getInstanceCcPageApi(params);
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
function openDetail(record: InstanceCcDTO) {
  const instanceId = record.instanceId ?? record.instance?.id;
  if (!instanceId) {
    return;
  }
  detailId.value = instanceId;
  detailOpen.value = true;
}

onMounted(async () => {
  // 状态字典走 web-options 缓存，含内置兜底，不会抛错
  statusOptions.value = await getInstanceStatusOptions();
  await loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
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
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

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
          <template v-if="column.key === 'code'">
            {{ instanceOf(record as InstanceCcDTO)?.code || '-' }}
          </template>
          <template v-if="column.key === 'title'">
            {{ instanceOf(record as InstanceCcDTO)?.title || '-' }}
          </template>
          <template v-if="column.key === 'templateName'">
            {{ instanceOf(record as InstanceCcDTO)?.templateName || '-' }}
          </template>
          <template v-if="column.key === 'applicantName'">
            {{ instanceOf(record as InstanceCcDTO)?.applicantName || '-' }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor(instanceOf(record as InstanceCcDTO)?.status)">
              {{ statusText(instanceOf(record as InstanceCcDTO)?.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'startTime'">
            {{ formatDateTime(instanceOf(record as InstanceCcDTO)?.startTime) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as InstanceCcDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button
              size="small"
              type="link"
              @click="openDetail(record as InstanceCcDTO)"
            >
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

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
