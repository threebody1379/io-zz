<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberCategoryTreeNode,
  MemberDTO,
  MemberPageQuery,
  MemberSource,
  WebOption,
} from '#/api/member';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  Select,
  Space,
  Table,
  Tag,
  TreeSelect,
} from 'ant-design-vue';

import {
  getMemberCategoryTreeApi,
  getMemberPageApi,
  getMemberSourceOptions,
  getMemberStatApi,
  getMemberStatusOptions,
} from '#/api/member';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import MemberDetail from './detail.vue';
import MemberUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  categoryId?: number;
  nicknameLike?: string;
  phone?: string;
  source?: MemberSource;
  status?: EnableStatus;
}>({
  categoryId: undefined,
  nicknameLike: undefined,
  phone: undefined,
  source: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MemberDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);

/** 会员分类：筛选下拉 + ID→名称映射（只读，不修改分类数据） */
interface CategoryTreeSelectData {
  children?: CategoryTreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

const categoryTreeData = ref<CategoryTreeSelectData[]>([]);
const categoryNameMap = ref<Map<number, string>>(new Map());

function categoryText(id?: number) {
  if (id === undefined || id === null) return '-';
  return categoryNameMap.value.get(id) ?? '-';
}

async function loadCategoryTree() {
  try {
    const tree = await getMemberCategoryTreeApi({ limitSize: 2000 });
    const nameMap = new Map<number, string>();
    const walk = (nodes: MemberCategoryTreeNode[]) => {
      nodes.forEach((node) => {
        nameMap.set(node.id, node.name);
        walk(node.children ?? []);
      });
    };
    walk(tree);
    categoryNameMap.value = nameMap;
    const convert = (nodes: MemberCategoryTreeNode[]): CategoryTreeSelectData[] =>
      nodes.map((node) => {
        const children = convert(node.children ?? []);
        return {
          children: children.length > 0 ? children : undefined,
          disabled: node.status === 'DISABLE',
          title: node.name,
          value: node.id,
        };
      });
    categoryTreeData.value = convert(tree);
  } catch {
    categoryTreeData.value = [];
    categoryNameMap.value = new Map();
  }
}

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情抽屉打开时定位的 Tab（会员数据下拉入口） */
const detailTab = ref<'account' | 'address' | 'base' | 'benefit' | 'invoice'>('base');

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberUpsert>>();

/** 会员统计（按状态分组计数，仅展示用，接口失败时不展示） */
const statLoading = ref(false);
const statRows = ref<{ count: number; status?: EnableStatus }[]>([]);

const statTotal = computed(() =>
  statRows.value.reduce((sum, item) => sum + item.count, 0),
);
/** 统计文案：总量 + 各状态分布，无数据时为空串（表格工具栏不渲染） */
const statText = computed(() => {
  if (statLoading.value || statRows.value.length === 0) {
    return '';
  }
  const parts = statRows.value.map(
    (item) => `${statusText(item.status)} ${item.count}`,
  );
  return `共 ${statTotal.value} 位会员 · ${parts.join(' · ')}`;
});

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'nickname', key: 'nickname', title: '昵称', width: 140 },
  { dataIndex: 'phone', key: 'phone', title: '手机号', width: 140 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '会员分类', width: 140 },
  { dataIndex: 'birthday', key: 'birthday', title: '生日', width: 130 },
  { dataIndex: 'source', key: 'source', title: '来源', width: 100 },
  { dataIndex: 'tags', key: 'tags', title: '标签', width: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 200 },
];

/** 「会员数据」下拉：直接打开详情对应 Tab（账户/权益/地址/发票） */
const memberDataTabs = [
  { key: 'base', label: '基本信息' },
  { key: 'account', label: '账户' },
  { key: 'benefit', label: '权益' },
  { key: 'address', label: '地址' },
  { key: 'invoice', label: '发票' },
] as const;

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function sourceText(source?: MemberSource) {
  return sourceOptions.value.find((item) => item.code === source)?.name ?? source ?? '-';
}

/** 打开详情抽屉（会员数据以 Tab 形式内嵌在详情中） */
function openDetail(row: MemberDTO, tab?: typeof detailTab.value) {
  detailId.value = row.id;
  detailTab.value = tab ?? 'base';
  detailOpen.value = true;
}

/** 加载会员统计（按状态分组计数，失败静默降级为不展示） */
async function loadStat() {
  statLoading.value = true;
  try {
    const rows = await getMemberStatApi({
      stat: {
        groupByFields: [{ field: 'status' }],
        items: [{ alias: 'count', statType: 'COUNT', field: 'id', distinct: true }],
        limit: 200,
      },
    });
    statRows.value = (rows ?? []).map((row) => ({
      status: row.status,
      count: Number(row.count ?? row.count_id ?? 0),
    }));
  } catch {
    statRows.value = [];
  } finally {
    statLoading.value = false;
  }
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { categoryId, nicknameLike, phone, source, status } = queryForm;
    const params: MemberPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (categoryId) params.categoryId = categoryId;
    if (nicknameLike) params.nicknameLike = nicknameLike;
    if (phone) params.phone = phone;
    if (source) params.source = source;
    if (status) params.status = status;
    const pageData = await getMemberPageApi(params);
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
  queryForm.categoryId = undefined;
  queryForm.nicknameLike = undefined;
  queryForm.phone = undefined;
  queryForm.source = undefined;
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

function openEdit(row: MemberDTO) {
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
  loadStat();
}

onMounted(() => {
  loadData();
  loadStat();
  loadCategoryTree();
  getMemberStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMemberSourceOptions().then((options) => {
    sourceOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="会员分类" name="categoryId">
        <TreeSelect
          v-model:value="queryForm.categoryId"
          allow-clear
          class="w-48"
          placeholder="请选择分类（精确匹配）"
          :tree-data="categoryTreeData"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="昵称" name="nicknameLike">
        <Input
          v-model:value="queryForm.nicknameLike"
          allow-clear
          class="w-48"
          placeholder="请输入昵称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="手机号" name="phone">
        <Input
          v-model:value="queryForm.phone"
          allow-clear
          class="w-48"
          placeholder="请输入手机号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="来源" name="source">
        <Select
          v-model:value="queryForm.source"
          allow-clear
          class="w-40"
          placeholder="请选择来源"
          :options="sourceOptions.map((item) => ({ label: item.name, value: item.code }))"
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
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增会员</Button>
      </template>
      <template #extra>
        <span v-if="statText" class="text-sm text-muted-foreground">{{ statText }}</span>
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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'categoryId'">
            {{ categoryText(record.categoryId) }}
          </template>
          <template v-if="column.key === 'source'">
            {{ sourceText(record.source) }}
          </template>
          <template v-if="column.key === 'tags'">
            <span v-if="!record.tags?.length">-</span>
            <span v-else class="flex flex-wrap items-center gap-1">
              <Tag v-for="tag in record.tags" :key="tag">{{ tag }}</Tag>
            </span>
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
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as MemberDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as MemberDTO)">修改</Button>
              <Dropdown :trigger="['click']">
                <Button size="small" type="link">会员数据</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item
                      v-for="item in memberDataTabs"
                      :key="item.key"
                      @click="openDetail(record as MemberDTO, item.key)"
                    >
                      {{ item.label }}
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="会员详情" width="900px">
      <!-- 每次打开重新挂载：按入口重置到目标 Tab，避免沿用上次手动切换的 Tab -->
      <MemberDetail v-if="detailOpen" :id="detailId" :tab="detailTab" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增会员' : '修改会员'"
      width="480px"
    >
      <MemberUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
