<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AgentDslDTO,
  AgentDslOptionGroups,
  AgentDslPageQuery,
  AgentDslType,
  EnableStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  Select,
  Space,
  Table,
  Tag,
  message,
} from 'ant-design-vue';

import { getAgentDslPageApi, getAgentDslWebOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import AgentChat from './chat.vue';
import AgentDslBinding from './binding.vue';
import AgentDslDetail from './detail.vue';
import AgentSessionHistory from './session.vue';
import AgentDslUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  type?: AgentDslType;
  status?: EnableStatus;
}>({
  code: undefined,
  nameLike: undefined,
  type: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<AgentDslDTO[]>([]);
const total = ref(0);

const options = ref<AgentDslOptionGroups>({
  types: [],
  saverTypes: [],
  features: [],
  toolTypes: [],
  statuses: [],
});

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const chatOpen = ref(false);
const chatAgent = ref<AgentDslDTO>();

/** 历史会话抽屉（全局会话回看，不按智能体过滤） */
const sessionOpen = ref(false);

/** 绑定 Skill / Tool / 知识库抽屉 */
const bindingOpen = ref(false);
const bindingAgentId = ref<number>();
const bindingAgentName = ref<string>('');
const bindingTab = ref<'skill' | 'tool' | 'knowledge'>('skill');

/** 类型 / 状态中文 */
function typeText(type?: AgentDslType) {
  return (
    options.value.types.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}
function statusText(status?: EnableStatus) {
  return (
    options.value.statuses.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

const statusOptions = ref<WebOption[]>([]);

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '名称', width: 180, ellipsis: true },
  { dataIndex: 'code', key: 'code', title: '编码', width: 160, ellipsis: true },
  { dataIndex: 'type', key: 'type', title: '类型', width: 140 },
  { dataIndex: 'saverType', key: 'saverType', title: '记忆存储', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  {
    dataIndex: 'binding',
    key: 'binding',
    title: '绑定 Skill/Tool/知识库',
    width: 230,
  },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 200,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, type, status } = queryForm;
    const params: AgentDslPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
      needSkills: true,
      needTools: true,
      needKnowledges: true,
    };
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (type) {
      params.type = type;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getAgentDslPageApi(params);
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
  queryForm.status = undefined;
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

function openDetail(row: AgentDslDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: AgentDslDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 开始对话：打开抽屉并带入智能体供应商/模型/提示词 */
function startChat(row: AgentDslDTO) {
  chatAgent.value = row;
  chatOpen.value = true;
}

/** 进入“绑定 Skill/Tool/知识库”抽屉，可指定默认 Tab（skill / tool / knowledge） */
function openBinding(
  row: AgentDslDTO,
  tab: 'skill' | 'tool' | 'knowledge' = 'skill',
) {
  bindingAgentId.value = row.id;
  bindingAgentName.value = row.name ?? '';
  bindingTab.value = tab;
  bindingOpen.value = true;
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

const upsertRef = ref<InstanceType<typeof AgentDslUpsert>>();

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
  getAgentDslWebOptions()
    .then((opts) => {
      options.value = opts;
      statusOptions.value = opts.statuses;
    })
    .catch(() => message.error('加载字典失败'));
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form
        class="mb-4 flex flex-wrap gap-3"
        layout="inline"
        :model="queryForm"
      >
        <Form.Item label="名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="智能体名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="智能体编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-40"
            placeholder="请选择类型"
            :options="
              options.types.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
            @change="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="
              statusOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
            @change="handleSearch"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 表头操作 -->
      <div class="mb-3 flex justify-end">
        <Space>
          <Button @click="sessionOpen = true">历史会话</Button>
          <Button type="primary" @click="openCreate">新增智能体</Button>
        </Space>
      </div>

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
        :scroll="{ x: 1240 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText((record as AgentDslDTO).type) }}
          </template>
          <template v-if="column.key === 'saverType'">
            {{
              options.saverTypes.find(
                (item) => item.code === (record as AgentDslDTO).saverType,
              )?.name ??
              (record as AgentDslDTO).saverType ??
              '-'
            }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as AgentDslDTO).status === 'ENABLE'
                  ? 'success'
                  : 'default'
              "
            >
              {{ statusText((record as AgentDslDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'binding'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openBinding(record as AgentDslDTO, 'skill')"
              >
                Skill ({{ (record as AgentDslDTO).skills?.length ?? 0 }})
              </Button>
              <Button
                size="small"
                type="link"
                @click="openBinding(record as AgentDslDTO, 'tool')"
              >
                Tool ({{ (record as AgentDslDTO).tools?.length ?? 0 }})
              </Button>
              <Button
                size="small"
                type="link"
                @click="openBinding(record as AgentDslDTO, 'knowledge')"
              >
                KB ({{ (record as AgentDslDTO).knowledges?.length ?? 0 }})
              </Button>
            </Space>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as AgentDslDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as AgentDslDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as AgentDslDTO)"
              >
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item
                      key="edit"
                      @click="openEdit(record as AgentDslDTO)"
                      >修改</Menu.Item
                    >
                    <Menu.Item
                      key="chat"
                      @click="startChat(record as AgentDslDTO)"
                    >
                      开始对话
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="智能体详情"
      width="1080px"
    >
      <AgentDslDetail v-if="detailOpen" :id="detailId!" />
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
      :title="upsertId === undefined ? '新增智能体' : '修改智能体'"
      width="1080px"
    >
      <AgentDslUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel"
            >取消</Button
          >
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

    <!-- 对话调试抽屉 -->
    <Drawer
      v-model:open="chatOpen"
      placement="right"
      title="对话调试"
      width="760px"
    >
      <AgentChat
        v-if="chatOpen"
        :agent-code="chatAgent?.code ?? ''"
        :agent-type="chatAgent?.type"
        :title="chatAgent?.name"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="chatOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 历史会话抽屉（左侧会话列表 + 右侧对话回放/续聊） -->
    <Drawer
      v-model:open="sessionOpen"
      placement="right"
      title="历史会话"
      width="1080px"
    >
      <AgentSessionHistory v-if="sessionOpen" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="sessionOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 绑定 Skill / Tool / 知识库抽屉 -->
    <Drawer
      v-model:open="bindingOpen"
      placement="right"
      :title="`智能体「${bindingAgentName || bindingAgentId}」绑定的 Skill / Tool / 知识库`"
      width="1080px"
      :footer="null"
    >
      <AgentDslBinding
        v-if="bindingOpen"
        :agent-id="bindingAgentId!"
        :agent-name="bindingAgentName"
        :tab="bindingTab"
        @close="bindingOpen = false"
      />
    </Drawer>
  </Page>
</template>
