<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreWarehouseDTO,
  WmsQualityResult,
  WmsQualitySourceType,
  WmsQualityTaskDTO,
  WmsQualityTaskQuery,
} from '#/api';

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
  getWmsCoreWarehouseListApi,
  getWmsQualityPageApi,
  getWmsQualityResultOptions,
  getWmsQualitySourceOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import WmsQualityDetail from './detail.vue';
import WmsQualityJudgeDrawer from './judge.vue';
import WmsQualityUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  result?: WmsQualityResult;
  sourceNo?: string;
  sourceType?: WmsQualitySourceType;
  warehouseId?: number;
}>({
  code: undefined,
  result: undefined,
  sourceNo: undefined,
  sourceType: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsQualityTaskDTO[]>([]);
const total = ref(0);

const sourceOptions = ref<{ code: string; name: string }[]>([]);
const resultOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);
const detailTask = ref<null | WmsQualityTaskDTO>(null);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsQualityUpsert>>();

const judgeOpen = ref(false);
const judgeTask = ref<null | WmsQualityTaskDTO>(null);
const judgeRef = ref<InstanceType<typeof WmsQualityJudgeDrawer>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '任务号', width: 170 },
  { dataIndex: 'sourceType', key: 'sourceType', title: '质检来源', width: 110 },
  { dataIndex: 'sourceNo', key: 'sourceNo', title: '来源单号', width: 160 },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '质检仓库',
    width: 140,
  },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 140 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 160 },
  { dataIndex: 'checkQty', key: 'checkQty', title: '待检数量', width: 110 },
  { dataIndex: 'result', key: 'result', title: '判定结果', width: 110 },
  { dataIndex: 'inspector', key: 'inspector', title: '质检人', width: 110 },
  { dataIndex: 'inspectTime', key: 'inspectTime', title: '质检时间', width: 170 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 240 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function resultColor(result?: WmsQualityResult) {
  if (result === 'PASS') return 'success';
  if (result === 'FAIL') return 'error';
  return 'default';
}

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function editable(result?: WmsQualityResult) {
  return result === undefined || result === 'PENDING';
}

function canJudge(result?: WmsQualityResult) {
  return result === 'PENDING' || result === 'FAIL';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsQualityTaskQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.sourceNo) params.sourceNo = queryForm.sourceNo.trim();
    if (queryForm.sourceType) params.sourceType = queryForm.sourceType;
    if (queryForm.result) params.result = queryForm.result;
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    const pageData = await getWmsQualityPageApi(params);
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
  queryForm.sourceNo = undefined;
  queryForm.sourceType = undefined;
  queryForm.result = undefined;
  queryForm.warehouseId = undefined;
  handleSearch();
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: WmsQualityTaskDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailTask.value = row;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsQualityTaskDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openJudge(row: WmsQualityTaskDTO) {
  judgeTask.value = row;
  judgeOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

async function handleJudgeSave() {
  await judgeRef.value?.submit();
}

function handleJudgeSuccess() {
  judgeOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getWmsQualitySourceOptions()
    .then((list) => {
      sourceOptions.value = list;
    })
    .catch(() => {
      sourceOptions.value = [];
    });
  getWmsQualityResultOptions()
    .then((list) => {
      resultOptions.value = list;
    })
    .catch(() => {
      resultOptions.value = [];
    });
  getWmsCoreWarehouseListApi({ limitSize: 500 })
    .then((list: WmsCoreWarehouseDTO[]) => {
      warehouseOptions.value = list.map((item) => ({
        label: item.name || item.code || String(item.id),
        value: item.id,
      }));
    })
    .catch(() => {
      warehouseOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-text-tertiary">
          质检任务只承载流程；判定不合格生成冻结单，复检合格由冻结单驱动解冻，冻结数量请以冻结单为准。
        </span>
      </template>
      <Form.Item label="任务号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入质检任务号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="来源单号" name="sourceNo">
        <Input
          v-model:value="queryForm.sourceNo"
          allow-clear
          class="w-44"
          placeholder="请输入来源单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="质检来源" name="sourceType">
        <Select
          v-model:value="queryForm.sourceType"
          :options="
            sourceOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择质检来源"
        />
      </Form.Item>
      <Form.Item label="判定结果" name="result">
        <Select
          v-model:value="queryForm.result"
          :options="
            resultOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-32"
          placeholder="请选择判定结果"
        />
      </Form.Item>
      <Form.Item label="质检仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增质检任务</Button>
      </template>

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
        :scroll="{ x: 1780 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'sourceType'">
            {{ optionText(sourceOptions, record.sourceType) }}
          </template>
          <template v-else-if="column.key === 'result'">
            <Tag :color="resultColor(record.result)">
              {{ optionText(resultOptions, record.result) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'checkQty'">
            {{ fmtQty(record.checkQty) }}
          </template>
          <template v-else-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-text-tertiary">
              {{ record.skuCode || '' }}
            </div>
          </template>
          <template v-else-if="column.key === 'inspectTime'">
            {{ formatDateTime(record.inspectTime) }}
          </template>
          <template v-else-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-else-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsQualityTaskDTO)"
              >
                详情
              </Button>
              <Button
                v-if="editable(record.result)"
                size="small"
                type="link"
                @click="openEdit(record as WmsQualityTaskDTO)"
              >
                修改
              </Button>
              <Button
                v-if="canJudge(record.result)"
                size="small"
                type="link"
                @click="openJudge(record as WmsQualityTaskDTO)"
              >
                {{ record.result === 'FAIL' ? '复检' : '判定' }}
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="质检任务详情"
      width="780px"
    >
      <WmsQualityDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button
            v-if="editable(detailTask?.result)"
            type="primary"
            @click="
              () => {
                const row = detailTask;
                if (!row) return;
                detailOpen = false;
                openEdit(row);
              }
            "
          >
            修改
          </Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增质检任务' : '修改质检任务'"
      width="min(900px, 92vw)"
    >
      <WmsQualityUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">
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

    <Drawer
      v-model:open="judgeOpen"
      destroy-on-close
      placement="right"
      :title="judgeTask?.result === 'FAIL' ? '质检复检' : '质检判定'"
      width="560px"
    >
      <WmsQualityJudgeDrawer
        v-if="judgeOpen && judgeTask"
        ref="judgeRef"
        :task="judgeTask"
        @success="handleJudgeSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!judgeRef?.saving" @click="judgeOpen = false">
            取消
          </Button>
          <Button
            :loading="!!judgeRef?.saving"
            type="primary"
            @click="handleJudgeSave"
          >
            确认判定
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
