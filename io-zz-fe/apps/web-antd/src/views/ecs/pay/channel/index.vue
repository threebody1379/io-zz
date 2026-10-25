<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  PayChannelDTO,
  PayChannelPageQuery,
  PayChannelScene,
  PayChannelType,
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

import { getPayChannelPageApi, getPayChannelWebOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import PayChannelDetail from './detail.vue';
import PayChannelUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  scene?: PayChannelScene;
  status?: EnableStatus;
  terminalNo?: string;
  type?: PayChannelType;
}>({
  code: undefined,
  nameLike: undefined,
  type: undefined,
  scene: undefined,
  terminalNo: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<PayChannelDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const sceneOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof PayChannelUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '渠道编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '渠道名称', minWidth: 160 },
  { dataIndex: 'type', key: 'type', title: '渠道类型', width: 130 },
  { dataIndex: 'scene', key: 'scene', title: '支付场景', width: 140 },
  { dataIndex: 'terminalNo', key: 'terminalNo', title: '绑定终端', width: 120 },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 90 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 字典 code → 文本 */
function optionText(options: WebOption[], code?: string) {
  if (!code) {
    return '-';
  }
  return options.find((item) => item.code === code)?.name ?? code;
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, scene, status, terminalNo, type } = queryForm;
    const params: PayChannelPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) params.code = code.trim();
    if (nameLike) params.nameLike = nameLike.trim();
    if (type) params.type = type;
    if (scene) params.scene = scene;
    if (terminalNo) params.terminalNo = terminalNo.trim();
    if (status) params.status = status;
    const pageData = await getPayChannelPageApi(params);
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
  queryForm.scene = undefined;
  queryForm.terminalNo = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: PayChannelDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: PayChannelDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(async () => {
  loadData();
  const groups = await getPayChannelWebOptions();
  typeOptions.value = groups.types ?? [];
  sceneOptions.value = groups.scenes ?? [];
  statusOptions.value = groups.statuses ?? [];
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="渠道编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-48"
            placeholder="请输入渠道编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="渠道名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-48"
            placeholder="请输入渠道名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="渠道类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-40"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="支付场景" name="scene">
          <Select
            v-model:value="queryForm.scene"
            allow-clear
            class="w-44"
            placeholder="请选择场景"
            :options="sceneOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="绑定终端" name="terminalNo">
          <Input
            v-model:value="queryForm.terminalNo"
            allow-clear
            class="w-36"
            placeholder="终端号"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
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

      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增渠道</Button>
      </div>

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
          <template v-if="column.key === 'type'">
            {{ optionText(typeOptions, record.type) }}
          </template>
          <template v-if="column.key === 'scene'">
            {{ optionText(sceneOptions, record.scene) }}
          </template>
          <template v-if="column.key === 'terminalNo'">
            {{ record.terminalNo || '-' }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ record.priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as PayChannelDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as PayChannelDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="渠道详情" width="640px">
      <PayChannelDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增渠道' : '修改渠道'"
      width="640px"
    >
      <PayChannelUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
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
