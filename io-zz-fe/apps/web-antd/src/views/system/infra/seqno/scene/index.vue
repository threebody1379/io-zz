<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  SeqnoParams,
  SeqnoResetType,
  SeqnoSceneDTO,
  SeqnoScenePageQuery,
  SeqnoStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getFoundationOwnerOptionsApi,
  getSeqnoResetTypeOptions,
  getSeqnoScenePageApi,
  getSeqnoStatusOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import SeqnoSceneDetail from './detail.vue';
import SeqnoSceneUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  owner?: string;
  paramsText?: string;
  resetType?: SeqnoResetType;
  status?: SeqnoStatus;
}>({
  nameLike: undefined,
  code: undefined,
  owner: undefined,
  resetType: undefined,
  status: undefined,
  paramsText: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<SeqnoSceneDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const resetTypeOptions = ref<WebOption[]>([]);
/** 归属服务下拉：注册中心后端服务列表 */
const ownerOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '场景编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '场景名称', width: 150 },
  { dataIndex: 'owner', key: 'owner', title: '归属服务', width: 150, ellipsis: true },
  { dataIndex: 'pattern', key: 'pattern', title: '编码规则', width: 280, ellipsis: true },
  { dataIndex: 'sample', key: 'sample', title: '示例编码', width: 220, ellipsis: true },
  { dataIndex: 'currentValue', key: 'currentValue', title: '当前流水', width: 110 },
  { dataIndex: 'resetType', key: 'resetType', title: '重置周期', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 140 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusColor(status?: SeqnoStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

/** 模板为空时展示兼容模式摘要 */
function ruleText(row: SeqnoSceneDTO) {
  if (row.pattern) {
    return row.pattern;
  }
  const parts = [row.prefix, row.datePattern].filter(Boolean);
  return `${parts.join('') || '(无前缀)'}[${row.seqLength ?? 5}位流水]`;
}

function parseParams(): SeqnoParams | undefined {
  const text = queryForm.paramsText?.trim();
  if (!text) {
    return undefined;
  }
  try {
    const parsed = JSON.parse(text) as unknown;
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      throw new Error('not an object');
    }
    return parsed as SeqnoParams;
  } catch {
    message.warning('模板参数必须是 JSON 对象，例如 {"channel":"WEB"}');
    return undefined;
  }
}

async function loadData() {
  loading.value = true;
  try {
    const params: SeqnoScenePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
      needSample: true,
    };
    if (queryForm.nameLike) {
      params.nameLike = queryForm.nameLike;
    }
    if (queryForm.code) {
      params.code = queryForm.code;
    }
    if (queryForm.owner) {
      params.owner = queryForm.owner;
    }
    if (queryForm.resetType) {
      params.resetType = queryForm.resetType;
    }
    if (queryForm.status) {
      params.status = queryForm.status;
    }
    const parsed = parseParams();
    if (parsed) {
      params.params = parsed;
    } else if (queryForm.paramsText?.trim()) {
      // JSON 非法时保留列表数据，仅跳过参数化预览
      params.needSample = false;
    }
    const pageData = await getSeqnoScenePageApi(params);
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
  queryForm.nameLike = undefined;
  queryForm.code = undefined;
  queryForm.owner = undefined;
  queryForm.resetType = undefined;
  queryForm.status = undefined;
  queryForm.paramsText = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: SeqnoSceneDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: SeqnoSceneDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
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

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof SeqnoSceneUpsert>>();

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
  getSeqnoStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getSeqnoResetTypeOptions().then((options) => {
    resetTypeOptions.value = options;
  });
  getFoundationOwnerOptionsApi()
    .then((options) => {
      ownerOptions.value = options;
    })
    .catch(() => {
      ownerOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-44"
          placeholder="场景名称模糊匹配"
        />
      </Form.Item>
      <Form.Item label="编码" name="code">
        <Input v-model:value="queryForm.code" allow-clear class="w-44" placeholder="场景编码" />
      </Form.Item>
      <Form.Item label="归属服务" name="owner">
        <Select
          v-model:value="queryForm.owner"
          allow-clear
          class="w-44"
          placeholder="请选择归属服务"
          :options="ownerOptions.map((item) => ({ label: item.name, value: item.code }))"
          show-search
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
      <Form.Item label="重置周期" name="resetType">
        <Select
          v-model:value="queryForm.resetType"
          allow-clear
          class="w-36"
          placeholder="请选择周期"
          :options="resetTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="模板参数" name="paramsText">
        <Input
          v-model:value="queryForm.paramsText"
          allow-clear
          class="w-64"
          placeholder="JSON，如 {&quot;channel&quot;:&quot;WEB&quot;}"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增场景</Button>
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
        :scroll="{ x: 1650 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'owner'">
            <span :title="(record as SeqnoSceneDTO).owner?.join('、')">
              {{ (record as SeqnoSceneDTO).owner?.join('、') || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'pattern'">
            <span :title="ruleText(record as SeqnoSceneDTO)">
              {{ ruleText(record as SeqnoSceneDTO) }}
            </span>
          </template>
          <template v-if="column.key === 'sample'">
            <span class="font-mono">{{ (record as SeqnoSceneDTO).sample || '-' }}</span>
          </template>
          <template v-if="column.key === 'resetType'">
            {{ optionText(resetTypeOptions, (record as SeqnoSceneDTO).resetType) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as SeqnoSceneDTO).status)">
              {{ optionText(statusOptions, (record as SeqnoSceneDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as SeqnoSceneDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as SeqnoSceneDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as SeqnoSceneDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="发号场景详情" width="820px">
      <SeqnoSceneDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增发号场景' : '修改发号场景'"
      width="640px"
    >
      <SeqnoSceneUpsert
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
  </Page>
</template>
