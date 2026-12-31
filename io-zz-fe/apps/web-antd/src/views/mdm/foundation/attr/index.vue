<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AttrDTO,
  AttrPageQuery,
  AttrType,
  AttrValueType,
  EnableStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
} from 'ant-design-vue';

import {
  getAttrPageApi,
  getAttrStatusOptions,
  getAttrTypeOptions,
  getAttrValueTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import AttrDetail from './detail.vue';
import AttrUpsert from './upsert.vue';

/** 当前属性域（表格页签，查询时作为固定条件） */
const activeTab = ref<AttrType>('MATERIAL');

/** 查询表单（属性域由页签决定，不在表单内） */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
  valueType?: AttrValueType;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
  valueType: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<AttrDTO[]>([]);
const total = ref(0);

/** 属性域 / 录入方式 / 状态下拉选项 */
const domainOptions = ref<WebOption[]>([]);
const valueTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof AttrUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '属性编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '属性名称', minWidth: 160 },
  { dataIndex: 'type', key: 'type', title: '属性域', width: 110 },
  { dataIndex: 'valueType', key: 'valueType', title: '录入方式', width: 110 },
  { dataIndex: 'options', key: 'options', title: '候选项', minWidth: 220 },
  { dataIndex: 'isRequired', key: 'isRequired', title: '必填', width: 90 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 130,
  },
];

/** 属性域 / 录入方式 → 文本 */
function domainText(type?: AttrType) {
  return domainOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function valueTypeText(valueType?: AttrValueType) {
  return valueTypeOptions.value.find((item) => item.code === valueType)?.name ?? valueType ?? '-';
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 候选项 → 展示文本 */
function optionsText(options?: AttrDTO['options']) {
  if (!options?.length) {
    return '-';
  }
  return options.map((item) => item.label || item.value).join('、');
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, status, valueType } = queryForm;
    const params: AttrPageQuery = {
      type: activeTab.value,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code?.trim()) params.code = code.trim();
    if (nameLike?.trim()) params.nameLike = nameLike.trim();
    if (status) params.status = status;
    if (valueType) params.valueType = valueType;
    const pageData = await getAttrPageApi(params);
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
  queryForm.status = undefined;
  queryForm.valueType = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 切换属性域：关掉抽屉、重置分页并按新域查询 */
watch(activeTab, () => {
  detailOpen.value = false;
  upsertOpen.value = false;
  pager.current = 1;
  loadData();
});

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: AttrDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: AttrDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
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

onMounted(() => {
  loadData();
  getAttrTypeOptions().then((options) => {
    domainOptions.value = options;
  });
  getAttrValueTypeOptions().then((options) => {
    valueTypeOptions.value = options;
  });
  getAttrStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          属性不绑定分类，按属性域（物料 / 供应商）隔离，域内全局可用。
        </span>
      </template>
      <Form.Item label="属性编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入属性编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="属性名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-48"
          placeholder="请输入属性名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="录入方式" name="valueType">
        <Select
          v-model:value="queryForm.valueType"
          allow-clear
          class="w-36"
          placeholder="请选择录入方式"
          :options="
            valueTypeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增属性</Button>
      </template>

      <!-- 属性域页签：切换后按所属域重新查询 -->
      <Tabs v-if="domainOptions.length" v-model:active-key="activeTab">
        <Tabs.TabPane
          v-for="item in domainOptions"
          :key="item.code"
          :tab="item.name"
        />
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
        row-key="id"
        :scroll="{ x: 1280 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'type'">
            {{ domainText(record.type) }}
          </template>
          <template v-if="column.key === 'valueType'">
            {{ valueTypeText(record.valueType) }}
          </template>
          <template v-if="column.key === 'options'">
            <span class="break-all">{{ optionsText(record.options) }}</span>
          </template>
          <template v-if="column.key === 'isRequired'">
            <Tag :color="record.isRequired ? 'orange' : 'default'">
              {{ record.isRequired ? '是' : '否' }}
            </Tag>
          </template>
          <template v-if="column.key === 'priority'">
            {{ record.priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as AttrDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as AttrDTO)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="属性详情"
      width="620px"
    >
      <AttrDetail :key="detailKey" :id="detailId" :attr-type="activeTab" />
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
      :title="upsertId === undefined ? '新增属性' : '修改属性'"
      width="560px"
    >
      <AttrUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :attr-type="activeTab"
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
  </Page>
</template>
