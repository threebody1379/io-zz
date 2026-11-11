<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  McpJsonSchema,
  McpToolDTO,
  McpToolPageQuery,
  McpToolType,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';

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

import { formatMcpSchema, getMcpToolPageApi } from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import ToolDetail from './detail.vue';

const props = defineProps<{
  /** 嵌入模式：隐藏页面级标题栏 */
  embedded?: boolean;
  /** 所属 MCP Server ID（嵌入模式由父组件传入；独立页面模式从路由 query 读取） */
  mcpServerId?: number;
  /** 所属 MCP Server 简要信息（用于展示服务器名） */
  serverName?: string;
}>();

const route = useRoute();

/** 实际使用的 MCP Server ID：prop 优先，其次路由 query */
const effectiveServerId = computed<number | undefined>(() => {
  if (props.mcpServerId !== undefined) {
    return props.mcpServerId;
  }
  const raw = route.query.mcpServerId;
  if (typeof raw === 'string') {
    const n = Number(raw);
    return Number.isFinite(n) && n > 0 ? n : undefined;
  }
  return undefined;
});

const typeOptions = ref<WebOption[]>([
  { code: 'TOOLS', name: '工具' },
  { code: 'RESOURCES', name: '资源' },
  { code: 'PROMPT', name: '提示词' },
]);

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<McpToolDTO[]>([]);
const total = ref(0);

const detailOpen = ref(false);
const detailId = ref<number>();

/** 查询区域 */
const queryForm = reactive<{
  nameLike?: string;
  type?: McpToolType;
}>({
  nameLike: undefined,
  type: undefined,
});

function typeText(type?: McpToolType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return '启用';
  }
  if (status === 'DISABLE') {
    return '禁用';
  }
  return '-';
}

/**
 * 工具描述展示文本：超过 64 字符以 … 截断
 * @description 后端返回完整 description，列表列宽有限，超出部分省略，
 * 完整内容通过 :title 在鼠标悬停时展示
 */
function descText(desc?: string) {
  if (!desc) {
    return '-';
  }
  return desc.length > 64 ? `${desc.slice(0, 64)}…` : desc;
}

/** 工具描述悬停全文（空值回退 -） */
function descTitle(desc?: string) {
  return desc || '-';
}

/**
 * 格式化 tool 入参/出参：超长截断，鼠标悬停显示完整 JSON
 */
function schemaText(schema: McpJsonSchema | null | undefined) {
  const text = formatMcpSchema(schema);
  return text.length > 42 ? `${text.slice(0, 42)}…` : text;
}

const columns: TableColumnsType = [
  { dataIndex: 'type', key: 'type', title: '类型', width: 90 },
  {
    dataIndex: 'name',
    key: 'name',
    title: '工具名称',
    width: 180,
    ellipsis: true,
  },
  {
    dataIndex: 'description',
    key: 'description',
    title: '描述',
    width: 240,
    ellipsis: true,
  },
  {
    dataIndex: 'inputSchema',
    key: 'inputSchema',
    title: '入参 Schema',
    width: 260,
    ellipsis: true,
  },
  {
    dataIndex: 'outputSchema',
    key: 'outputSchema',
    title: '出参 Schema',
    width: 260,
    ellipsis: true,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 90,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const serverId = effectiveServerId.value;
    const params: McpToolPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    // mcpServerId 为空时查询全部工具（跨 Server 视角，用于「工具管理」聚合页）
    if (serverId !== undefined) {
      params.mcpServerId = serverId;
    }
    if (queryForm.nameLike) {
      params.nameLike = queryForm.nameLike;
    }
    if (queryForm.type) {
      params.type = queryForm.type;
    }
    const pageData = await getMcpToolPageApi(params);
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
  queryForm.type = undefined;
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

function openDetail(row: McpToolDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 嵌入模式下 mcpServerId 变化时重新加载 */
watch(
  () => props.mcpServerId,
  () => {
    if (props.embedded) {
      pager.current = 1;
      loadData();
    }
  },
);

onMounted(() => {
  loadData();
});
</script>

<template>
  <Page v-if="!embedded">
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-base font-medium">
          Tools 管理 · {{ serverName || `MCP Server #${effectiveServerId}` }}
        </span>
      </template>
      <Form.Item label="工具名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-44"
          placeholder="工具名称模糊匹配"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="类型" name="type">
        <Select
          v-model:value="queryForm.type"
          allow-clear
          class="w-36"
          placeholder="工具类型"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          @change="handleSearch"
        />
      </Form.Item>
    </QueryCard>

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
          <template v-if="column.key === 'type'">
            {{ typeText((record as McpToolDTO).type) }}
          </template>
          <template v-if="column.key === 'description'">
            <span :title="descTitle((record as McpToolDTO).description)">
              {{ descText((record as McpToolDTO).description) }}
            </span>
          </template>
          <template v-if="column.key === 'inputSchema'">
            <span :title="formatMcpSchema((record as McpToolDTO).inputSchema)">
              {{ schemaText((record as McpToolDTO).inputSchema) }}
            </span>
          </template>
          <template v-if="column.key === 'outputSchema'">
            <span :title="formatMcpSchema((record as McpToolDTO).outputSchema)">
              {{ schemaText((record as McpToolDTO).outputSchema) }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as McpToolDTO).status === 'ENABLE'
                  ? 'success'
                  : 'default'
              "
            >
              {{ statusText((record as McpToolDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as McpToolDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button
              size="small"
              type="link"
              @click="openDetail(record as McpToolDTO)"
            >
              详情
            </Button>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="Tool 详情"
      width="760px"
    >
      <ToolDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>

  <!-- 嵌入模式：主要经 MCP Server 列表「查看 Tools」抽屉打开 -->
  <div v-else>
    <TableCard>
      <template #actions>
        <Button @click="loadData">刷新</Button>
      </template>
      <template #extra>
        <span class="text-sm text-muted-foreground">共 {{ total }} 个 Tools</span>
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
        :scroll="{ x: 1250 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText((record as McpToolDTO).type) }}
          </template>
          <template v-if="column.key === 'description'">
            <span :title="descTitle((record as McpToolDTO).description)">
              {{ descText((record as McpToolDTO).description) }}
            </span>
          </template>
          <template v-if="column.key === 'inputSchema'">
            <span :title="formatMcpSchema((record as McpToolDTO).inputSchema)">
              {{ schemaText((record as McpToolDTO).inputSchema) }}
            </span>
          </template>
          <template v-if="column.key === 'outputSchema'">
            <span :title="formatMcpSchema((record as McpToolDTO).outputSchema)">
              {{ schemaText((record as McpToolDTO).outputSchema) }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as McpToolDTO).status === 'ENABLE' ? 'success' : 'default'
              "
            >
              {{ statusText((record as McpToolDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as McpToolDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button
              size="small"
              type="link"
              @click="openDetail(record as McpToolDTO)"
            >
              详情
            </Button>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="Tool 详情"
      width="760px"
    >
      <ToolDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
