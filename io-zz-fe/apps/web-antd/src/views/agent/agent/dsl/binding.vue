<script setup lang="ts">
import type {
  AgentDslOptionGroups,
  AgentToolType,
  SkillContextItem,
  SkillDTO,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { useRoute, useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import SkillContextEditor from '../../skill/context-editor.vue';

import {
  Button,
  Card,
  Drawer,
  InputNumber,
  Popconfirm,
  Radio,
  Select,
  Space,
  Spin,
  TabPane,
  Table,
  Tabs,
  Tag,
  message,
} from 'ant-design-vue';

import {
  getAgentDslDetailApi,
  getAgentDslWebOptions,
  getInnerToolPageApi,
  getKnowledgeListApi,
  getMcpServerListApi,
  getMcpToolPageApi,
  getSkillListApi,
  getToolPageApi,
  normalizeSkillContext,
  upsertAgentDslApi,
  upsertAgentSkillApi,
  upsertAgentToolApi,
} from '#/api';

const route = useRoute();
const router = useRouter();

const props = defineProps<{
  /** 智能体 ID（以组件形式嵌入抽屉时由父级传入；缺省则从路由 query 读取） */
  agentId?: number;
  /** 智能体名称 */
  agentName?: string;
  /** 默认激活的 Tab */
  tab?: 'skill' | 'tool' | 'knowledge';
}>();

const emit = defineEmits<{ close: [] }>();

/** 嵌入抽屉时优先用 props，否则回退到路由 query（兼容独立路由页） */
const agentId = computed<number>(() => props.agentId ?? Number(route.query.agentId));
const agentName = computed(
  () => props.agentName || (route.query.name as string) || '',
);
/** 是否以组件形式嵌入抽屉：嵌入时去掉重复的页面外壳与标题，避免一层嵌套 */
const embedded = computed(() => props.agentId !== undefined);

const loading = ref(false);
const detailData = ref<null | {
  skills?: { id?: number; skillId?: number; priority?: number }[];
  tools?: {
    id?: number;
    type?: string;
    toolName?: string;
    priority?: number;
    status?: string;
  }[];
  knowledges?: {
    id?: number;
    knowledgeId?: number;
    knowledgeCode?: string;
    topK?: number;
    similarityThreshold?: number;
  }[];
}>(null);

const options = ref<AgentDslOptionGroups>({
  types: [],
  saverTypes: [],
  features: [],
  toolTypes: [],
  statuses: [],
});

/** skillId → 技能名称（技能列表反查名称） */
const skillNameMap = ref<Map<number, string>>(new Map());

/** knowledgeId → 知识库名称（知识库列表反查名称） */
const knowledgeNameMap = ref<Map<number, string>>(new Map());
/** 可绑定知识库（用户知识库池） */
const knowledgeOptions = ref<{ id: number; name: string }[]>([]);

const activeTab = ref<'skill' | 'tool' | 'knowledge'>('skill');

const skillCount = computed(() => detailData.value?.skills?.length ?? 0);
const toolCount = computed(() => detailData.value?.tools?.length ?? 0);
const knowledgeCount = computed(() => detailData.value?.knowledges?.length ?? 0);

/* ----------------------------- 选项数据 ----------------------------- */
/** 可绑定技能（用户技能池，含 context 用于自动带出） */
const skillOptions = ref<{ id: number; name: string }[]>([]);
/** 技能全量 DTO（保留 context 等字段） */
const skillList = ref<SkillDTO[]>([]);
/** 内置工具（运行时注册） */
const innerToolOptions = ref<{ name: string }[]>([]);
/** MCP Server 列表 */
const mcpServers = ref<{ id: number; name: string }[]>([]);
/** 选中 MCP Server 后加载的工具 */
const mcpTools = ref<{ id: number; name: string }[]>([]);
/** 自定义工具（用户 HTTP 工具池） */
const customTools = ref<{ id: number; name: string }[]>([]);

async function loadCustomTools() {
  customTools.value = [];
  try {
    const data = await getToolPageApi({ pageSize: 9999 });
    customTools.value = (data.records ?? [])
      .filter((t) => t.id != null)
      .map((t) => ({ id: t.id!, name: t.name ?? '' }));
  } catch {
    customTools.value = [];
  }
}

async function loadOptions() {
  try {
    options.value = await getAgentDslWebOptions();
  } catch {
    /* 使用空字典兜底 */
  }
}

async function loadSkills() {
  try {
    const list = await getSkillListApi();
    skillList.value = list;
    const map = new Map<number, string>();
    const opts: { id: number; name: string }[] = [];
    for (const item of list) {
      if (item.id == null) {
        continue;
      }
      map.set(item.id, item.name ?? '-');
      opts.push({ id: item.id, name: item.name ?? '' });
    }
    skillNameMap.value = map;
    skillOptions.value = opts;
  } catch {
    skillList.value = [];
    skillNameMap.value = new Map();
    skillOptions.value = [];
  }
}

async function loadInnerTools() {
  try {
    const data = await getInnerToolPageApi({ page: 1, pageSize: 9999 });
    innerToolOptions.value = (data.records ?? [])
      .filter((t) => t.toolName)
      .map((t) => ({ name: t.toolName! }));
  } catch {
    innerToolOptions.value = [];
  }
}

async function loadMcpServers() {
  try {
    const list = await getMcpServerListApi({});
    mcpServers.value = list
      .filter((s) => s.id != null)
      .map((s) => ({ id: s.id!, name: s.name ?? '' }));
  } catch {
    mcpServers.value = [];
  }
}

async function loadMcpTools(serverId: number) {
  mcpTools.value = [];
  try {
    const data = await getMcpToolPageApi({ mcpServerId: serverId, pageSize: 9999 });
    mcpTools.value = (data.records ?? [])
      .filter((t) => t.id != null)
      .map((t) => ({ id: t.id!, name: t.name ?? '' }));
  } catch {
    mcpTools.value = [];
  }
}

/* ----------------------------- 详情加载 ----------------------------- */
/** 加载知识库池（用于绑定选择 + 反查名称） */
async function loadKnowledge() {
  try {
    const list = await getKnowledgeListApi();
    const map = new Map<number, string>();
    const opts: { id: number; name: string }[] = [];
    for (const item of list) {
      if (item.id == null) {
        continue;
      }
      map.set(item.id, item.name ?? '-');
      opts.push({ id: item.id, name: item.name ?? '' });
    }
    knowledgeNameMap.value = map;
    knowledgeOptions.value = opts;
  } catch {
    knowledgeNameMap.value = new Map();
    knowledgeOptions.value = [];
  }
}

async function loadDetail() {
  const id = agentId.value;
  if (!id || Number.isNaN(id)) {
    message.error('缺少智能体 ID');
    detailData.value = null;
    return;
  }
  loading.value = true;
  try {
    const detail = await getAgentDslDetailApi(id);
    detailData.value = {
      skills: detail.skills,
      tools: detail.tools,
      knowledges: detail.knowledges,
    };
  } catch {
    message.error('加载绑定信息失败');
    detailData.value = null;
  } finally {
    loading.value = false;
  }
}

watch(
  () => [route.query, props.agentId, props.tab],
  async () => {
    const tab = (route.query.tab as string) || props.tab;
    activeTab.value =
      tab === 'tool' ? 'tool' : tab === 'knowledge' ? 'knowledge' : 'skill';
    await Promise.all([loadOptions(), loadSkills(), loadKnowledge()]);
    await loadDetail();
  },
  { immediate: true },
);

function goBack() {
  if (props.agentId !== undefined) {
    emit('close');
  } else {
    router.push({ name: 'AgentDsl' });
  }
}

/* ----------------------------- 绑定技能 ----------------------------- */
const bindSkillOpen = ref(false);
const skillSaving = ref(false);
const bindSkillId = ref<number>();
const bindSkillPriority = ref<number>();
/** 绑定技能的上下文参数（选中技能后自动带出 skill.context，可编辑覆盖） */
const bindSkillContext = ref<SkillContextItem[]>([]);

/** 选择技能后，自动带出该技能预设的 context（深拷贝，避免直接改到列表源） */
watch(bindSkillId, (id) => {
  const skill = skillList.value.find((s) => s.id === id);
  bindSkillContext.value = skill?.context
    ? skill.context.map((c) => ({ ...c }))
    : [];
});

function openBindSkill() {
  bindSkillId.value = undefined;
  bindSkillPriority.value = undefined;
  bindSkillContext.value = [];
  bindSkillOpen.value = true;
}

async function submitBindSkill() {
  if (!bindSkillId.value) {
    message.warning('请选择技能');
    return;
  }
  skillSaving.value = true;
  try {
    await upsertAgentSkillApi({
      agentId: agentId.value,
      skillId: bindSkillId.value,
      priority: bindSkillPriority.value,
      context: normalizeSkillContext(bindSkillContext.value),
    });
    message.success('绑定技能成功');
    bindSkillOpen.value = false;
    activeTab.value = 'skill';
    await loadDetail();
  } catch {
    message.error('绑定技能失败');
  } finally {
    skillSaving.value = false;
  }
}

/* ----------------------------- 绑定工具 ----------------------------- */
const bindToolOpen = ref(false);
const toolSaving = ref(false);
const bindToolType = ref<AgentToolType>('INNER');
const bindToolInnerName = ref<string>();
const bindToolServerId = ref<number>();
const bindToolToolId = ref<number>();
const bindToolCustomId = ref<number>();
const bindToolPriority = ref<number>();

function resetBindTool() {
  bindToolType.value = 'INNER';
  bindToolInnerName.value = undefined;
  bindToolServerId.value = undefined;
  bindToolToolId.value = undefined;
  bindToolCustomId.value = undefined;
  bindToolPriority.value = undefined;
  mcpTools.value = [];
}

function openBindTool() {
  resetBindTool();
  void loadInnerTools();
  void loadMcpServers();
  void loadCustomTools();
  bindToolOpen.value = true;
}

watch(bindToolType, () => {
  bindToolInnerName.value = undefined;
  bindToolServerId.value = undefined;
  bindToolToolId.value = undefined;
  bindToolCustomId.value = undefined;
  mcpTools.value = [];
});

watch(bindToolServerId, (id) => {
  bindToolToolId.value = undefined;
  if (id) {
    void loadMcpTools(id);
  } else {
    mcpTools.value = [];
  }
});

async function submitBindTool() {
  const base = {
    agentId: agentId.value,
    priority: bindToolPriority.value,
    status: 'ENABLE' as const,
  };
  let params: {
    agentId: number;
    type: AgentToolType;
    toolName: string;
    priority?: number;
    status: 'ENABLE';
    mcpToolId?: number;
    toolId?: number;
  };
  if (bindToolType.value === 'INNER') {
    if (!bindToolInnerName.value) {
      message.warning('请选择内置工具');
      return;
    }
    params = { ...base, type: 'INNER', toolName: bindToolInnerName.value };
  } else if (bindToolType.value === 'TOOL') {
    if (!bindToolCustomId.value) {
      message.warning('请选择自定义工具');
      return;
    }
    const tool = customTools.value.find((t) => t.id === bindToolCustomId.value);
    params = {
      ...base,
      type: 'TOOL',
      toolName: tool?.name ?? '',
      toolId: bindToolCustomId.value,
    };
  } else if (bindToolType.value === 'MCP') {
    if (!bindToolToolId.value) {
      message.warning('请选择 MCP 工具');
      return;
    }
    const tool = mcpTools.value.find((t) => t.id === bindToolToolId.value);
    params = {
      ...base,
      type: 'MCP',
      toolName: tool?.name ?? '',
      mcpToolId: bindToolToolId.value,
    };
  } else {
    message.warning('请选择工具来源');
    return;
  }
  toolSaving.value = true;
  try {
    await upsertAgentToolApi(params);
    message.success('绑定工具成功');
    bindToolOpen.value = false;
    activeTab.value = 'tool';
    await loadDetail();
  } catch {
    message.error('绑定工具失败');
  } finally {
    toolSaving.value = false;
  }
}

/* ----------------------------- 解除绑定 ----------------------------- */
const unbinding = ref(false);

/** 解除技能绑定（按关联 id 走 agent-dsl/upsert 的 disableSkills） */
async function unbindSkill(relationId?: number) {
  if (!agentId.value || Number.isNaN(agentId.value)) {
    message.error('缺少智能体 ID');
    return;
  }
  if (relationId === undefined) {
    return;
  }
  unbinding.value = true;
  try {
    await upsertAgentDslApi({ id: agentId.value, disableSkills: [relationId] });
    message.success('解除技能绑定成功');
    await loadDetail();
  } catch {
    message.error('解除技能绑定失败');
  } finally {
    unbinding.value = false;
  }
}

/** 解除工具绑定（按关联 id 走 agent-dsl/upsert 的 disableTools） */
async function unbindTool(relationId?: number) {
  if (!agentId.value || Number.isNaN(agentId.value)) {
    message.error('缺少智能体 ID');
    return;
  }
  if (relationId === undefined) {
    return;
  }
  unbinding.value = true;
  try {
    await upsertAgentDslApi({ id: agentId.value, disableTools: [relationId] });
    message.success('解除工具绑定成功');
    await loadDetail();
  } catch {
    message.error('解除工具绑定失败');
  } finally {
    unbinding.value = false;
  }
}

/* ----------------------------- 绑定知识库 ----------------------------- */
const bindKnowledgeOpen = ref(false);
const knowledgeSaving = ref(false);
const bindKnowledgeId = ref<number>();
/** 编辑时的关联 ID（agent_knowledge.id）；为空表示新增绑定 */
const bindKnowledgeEditId = ref<number>();
/** 召回数量 topK：绑定时设置，该知识库下所有集合共用；留空取默认值 */
const bindKnowledgeTopK = ref<number>();
/** 相似度阈值：绑定时设置，低于该值的结果丢弃；留空表示不过滤 */
const bindKnowledgeSimilarityThreshold = ref<number>();

/** 是否处于「编辑已绑定参数」模式 */
const isEditingKnowledgeBind = computed(() => bindKnowledgeEditId.value !== undefined);

function openBindKnowledge() {
  bindKnowledgeEditId.value = undefined;
  bindKnowledgeId.value = undefined;
  bindKnowledgeTopK.value = undefined;
  bindKnowledgeSimilarityThreshold.value = undefined;
  bindKnowledgeOpen.value = true;
}

/** 已绑定知识库行（编辑检索参数用） */
interface KnowledgeBindRow {
  id?: number;
  knowledgeId?: number;
  similarityThreshold?: number;
  topK?: number;
}

/** 编辑已绑定知识库的检索参数（topK / 相似度阈值） */
function openEditKnowledgeBind(row: KnowledgeBindRow) {
  bindKnowledgeEditId.value = row.id;
  bindKnowledgeId.value = row.knowledgeId;
  bindKnowledgeTopK.value = row.topK;
  bindKnowledgeSimilarityThreshold.value = row.similarityThreshold;
  bindKnowledgeOpen.value = true;
}

async function submitBindKnowledge() {
  if (!bindKnowledgeId.value) {
    message.warning('请选择知识库');
    return;
  }
  knowledgeSaving.value = true;
  try {
    await upsertAgentDslApi({
      id: agentId.value,
      knowledges: [
        {
          ...(bindKnowledgeEditId.value === undefined
            ? {}
            : { id: bindKnowledgeEditId.value }),
          knowledgeId: bindKnowledgeId.value,
          // 留空即不传：修改时后端按 null 清空该参数（回落默认），新增时取数据库默认值
          ...(bindKnowledgeTopK.value === undefined
            ? {}
            : { topK: bindKnowledgeTopK.value }),
          ...(bindKnowledgeSimilarityThreshold.value === undefined
            ? {}
            : { similarityThreshold: bindKnowledgeSimilarityThreshold.value }),
        },
      ],
    });
    message.success(isEditingKnowledgeBind.value ? '修改成功' : '绑定知识库成功');
    bindKnowledgeOpen.value = false;
    activeTab.value = 'knowledge';
    await loadDetail();
  } catch {
    message.error(isEditingKnowledgeBind.value ? '修改失败' : '绑定知识库失败');
  } finally {
    knowledgeSaving.value = false;
  }
}

/** 解除知识库绑定（按关联 id 走 agent-dsl/upsert 的 disableKnowledges） */
async function unbindKnowledge(relationId?: number) {
  if (!agentId.value || Number.isNaN(agentId.value)) {
    message.error('缺少智能体 ID');
    return;
  }
  if (relationId === undefined) {
    return;
  }
  unbinding.value = true;
  try {
    await upsertAgentDslApi({ id: agentId.value, disableKnowledges: [relationId] });
    message.success('解除知识库绑定成功');
    await loadDetail();
  } catch {
    message.error('解除知识库绑定失败');
  } finally {
    unbinding.value = false;
  }
}
</script>

<template>
  <component :is="embedded ? 'div' : Page">
    <component :is="embedded ? 'div' : Card">
      <div
        class="mb-4 flex items-center gap-3"
        :class="embedded ? 'justify-end' : 'justify-between'"
      >
        <div v-if="!embedded" class="flex items-center gap-3">
          <Button @click="goBack">返回</Button>
          <span class="text-base font-semibold">
            智能体「{{ agentName || agentId }}」绑定的 Skill / Tool / 知识库
          </span>
        </div>
        <Space>
          <Button type="primary" @click="openBindSkill">绑定技能</Button>
          <Button type="primary" @click="openBindTool">绑定工具</Button>
          <Button type="primary" @click="openBindKnowledge">绑定知识库</Button>
        </Space>
      </div>

      <Spin :spinning="loading">
        <Tabs v-model:activeKey="activeTab">
          <!-- 技能 -->
          <TabPane key="skill" :tab="`技能 (${skillCount})`">
            <Table
              v-if="detailData?.skills?.length"
              :columns="[
                { title: '技能', dataIndex: 'skillId', key: 'skillId' },
                {
                  title: '优先级',
                  dataIndex: 'priority',
                  key: 'priority',
                  width: 100,
                },
                { title: '操作', key: 'operation', width: 90 },
              ]"
              :data-source="detailData.skills"
              :pagination="false"
              row-key="id"
              size="small"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'skillId'">
                  {{
                    skillNameMap.get(
                      (record as { skillId?: number }).skillId ?? -1,
                    ) ||
                    (record as { skillId?: number }).skillId ||
                    '-'
                  }}
                </template>
                <template v-else-if="column.key === 'priority'">
                  {{ (record as { priority?: number }).priority ?? '-' }}
                </template>
                <template v-else-if="column.key === 'operation'">
                  <Popconfirm
                    title="确认解除该技能绑定？"
                    :ok-button-props="{ loading: unbinding }"
                    @confirm="unbindSkill((record as { id?: number }).id)"
                  >
                    <Button danger size="small" type="link">解除</Button>
                  </Popconfirm>
                </template>
              </template>
            </Table>
            <div v-else class="text-sm text-muted-foreground">未挂载技能</div>
          </TabPane>

          <!-- 工具 -->
          <TabPane key="tool" :tab="`工具 (${toolCount})`">
            <Table
              v-if="detailData?.tools?.length"
              :columns="[
                { title: '来源', dataIndex: 'type', key: 'type', width: 100 },
                { title: '工具名', dataIndex: 'toolName', key: 'toolName' },
                {
                  title: '优先级',
                  dataIndex: 'priority',
                  key: 'priority',
                  width: 80,
                },
                { title: '状态', dataIndex: 'status', key: 'status', width: 90 },
                { title: '操作', key: 'operation', width: 90 },
              ]"
              :data-source="detailData.tools"
              :pagination="false"
              row-key="id"
              size="small"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'type'">
                  {{
                    options.toolTypes.find(
                      (item) => item.code === (record as { type?: string }).type,
                    )?.name ||
                    (record as { type?: string }).type ||
                    '-'
                  }}
                </template>
                <template v-else-if="column.key === 'status'">
                  <Tag
                    :color="
                      (record as { status?: string }).status === 'ENABLE'
                        ? 'success'
                        : 'default'
                    "
                  >
                    {{
                      options.statuses.find(
                        (item) =>
                          item.code === (record as { status?: string }).status,
                      )?.name ||
                      (record as { status?: string }).status ||
                      '-'
                    }}
                  </Tag>
                </template>
                <template v-else-if="column.key === 'priority'">
                  {{ (record as { priority?: number }).priority ?? '-' }}
                </template>
                <template v-else-if="column.key === 'operation'">
                  <Popconfirm
                    title="确认解除该工具绑定？"
                    :ok-button-props="{ loading: unbinding }"
                    @confirm="unbindTool((record as { id?: number }).id)"
                  >
                    <Button danger size="small" type="link">解除</Button>
                  </Popconfirm>
                </template>
              </template>
            </Table>
            <div v-else class="text-sm text-muted-foreground">未挂载工具</div>
          </TabPane>

          <!-- 知识库 -->
          <TabPane key="knowledge" :tab="`知识库 (${knowledgeCount})`">
            <Table
              v-if="detailData?.knowledges?.length"
              :columns="[
                { title: '知识库', key: 'knowledgeId', dataIndex: 'knowledgeId' },
                { title: '编码', dataIndex: 'knowledgeCode', key: 'knowledgeCode' },
                { title: '召回数量', dataIndex: 'topK', key: 'topK', width: 90 },
                { title: '相似度阈值', dataIndex: 'similarityThreshold', key: 'similarityThreshold', width: 100 },
                { title: '操作', key: 'operation', width: 140 },
              ]"
              :data-source="detailData.knowledges"
              :pagination="false"
              row-key="id"
              size="small"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'knowledgeId'">
                  {{
                    knowledgeNameMap.get(
                      (record as { knowledgeId?: number }).knowledgeId ?? -1,
                    ) ||
                    (record as { knowledgeId?: number }).knowledgeId ||
                    '-'
                  }}
                </template>
                <template v-else-if="column.key === 'topK'">
                  {{ (record as { topK?: number }).topK ?? '-' }}
                </template>
                <template v-else-if="column.key === 'similarityThreshold'">
                  {{ (record as { similarityThreshold?: number }).similarityThreshold ?? '-' }}
                </template>
                <template v-else-if="column.key === 'operation'">
                  <Button
                    size="small"
                    type="link"
                    @click="openEditKnowledgeBind(record as KnowledgeBindRow)"
                  >
                    编辑
                  </Button>
                  <Popconfirm
                    title="确认解除该知识库绑定？"
                    :ok-button-props="{ loading: unbinding }"
                    @confirm="unbindKnowledge((record as { id?: number }).id)"
                  >
                    <Button danger size="small" type="link">解除</Button>
                  </Popconfirm>
                </template>
              </template>
            </Table>
            <div v-else class="text-sm text-muted-foreground">未挂载知识库</div>
          </TabPane>
        </Tabs>
      </Spin>
    </component>
  </component>

    <!-- 绑定技能抽屉 -->
    <Drawer
      v-model:open="bindSkillOpen"
      placement="right"
      title="绑定技能"
      width="480px"
    >
      <div class="flex flex-col gap-4">
        <div>
          <div class="mb-1 text-sm">技能<span class="text-red-500">*</span></div>
          <Select
            v-model:value="bindSkillId"
            class="w-full"
            placeholder="请选择技能"
            :options="
              skillOptions.map((item) => ({
                label: item.name,
                value: item.id,
              }))
            "
          />
        </div>
        <div>
          <div class="mb-1 text-sm">优先级</div>
          <InputNumber
            v-model:value="bindSkillPriority"
            class="w-full"
            :min="0"
            placeholder="越小越优先，可空"
          />
        </div>
        <div>
          <div class="mb-1 text-sm">上下文参数（Context）</div>
          <SkillContextEditor v-model="bindSkillContext" />
          <div class="mt-1 text-xs text-muted-foreground">
            选中技能后自动带出该技能预设的上下文参数，可在此编辑覆盖（留空表示不传）
          </div>
        </div>
      </div>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="skillSaving" @click="bindSkillOpen = false"
            >取消</Button
          >
          <Button
            :loading="skillSaving"
            type="primary"
            @click="submitBindSkill"
          >
            确定
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 绑定工具抽屉 -->
    <Drawer
      v-model:open="bindToolOpen"
      placement="right"
      title="绑定工具"
      width="480px"
    >
      <div class="flex flex-col gap-4">
        <div>
          <div class="mb-1 text-sm">工具来源<span class="text-red-500">*</span></div>
          <Radio.Group v-model:value="bindToolType">
            <Radio value="INNER">内置工具</Radio>
            <Radio value="MCP">MCP 工具</Radio>
            <Radio value="TOOL">自定义工具</Radio>
          </Radio.Group>
        </div>

        <!-- 内置工具 -->
        <template v-if="bindToolType === 'INNER'">
          <div>
            <div class="mb-1 text-sm">内置工具<span class="text-red-500">*</span></div>
            <Select
              v-model:value="bindToolInnerName"
              class="w-full"
              placeholder="请选择内置工具"
              show-search
              :options="
                innerToolOptions.map((item) => ({
                  label: item.name,
                  value: item.name,
                }))
              "
            />
          </div>
        </template>

        <!-- 自定义工具 -->
        <template v-else-if="bindToolType === 'TOOL'">
          <div>
            <div class="mb-1 text-sm">自定义工具<span class="text-red-500">*</span></div>
            <Select
              v-model:value="bindToolCustomId"
              class="w-full"
              placeholder="请选择自定义工具"
              show-search
              :options="
                customTools.map((item) => ({
                  label: item.name,
                  value: item.id,
                }))
              "
            />
          </div>
        </template>

        <!-- MCP 工具 -->
        <template v-else>
          <div>
            <div class="mb-1 text-sm">MCP Server<span class="text-red-500">*</span></div>
            <Select
              v-model:value="bindToolServerId"
              class="w-full"
              placeholder="请选择 MCP Server"
              :options="
                mcpServers.map((item) => ({
                  label: item.name,
                  value: item.id,
                }))
              "
            />
          </div>
          <div>
            <div class="mb-1 text-sm">具体工具<span class="text-red-500">*</span></div>
            <Select
              v-model:value="bindToolToolId"
              class="w-full"
              placeholder="请选择具体工具"
              :disabled="!bindToolServerId"
              :options="
                mcpTools.map((item) => ({
                  label: item.name,
                  value: item.id,
                }))
              "
            />
          </div>
        </template>

        <div>
          <div class="mb-1 text-sm">优先级</div>
          <InputNumber
            v-model:value="bindToolPriority"
            class="w-full"
            :min="0"
            placeholder="越小越优先，可空"
          />
        </div>
      </div>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="toolSaving" @click="bindToolOpen = false">取消</Button>
          <Button :loading="toolSaving" type="primary" @click="submitBindTool">
            确定
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 绑定知识库抽屉 -->
    <Drawer
      v-model:open="bindKnowledgeOpen"
      placement="right"
      :title="isEditingKnowledgeBind ? '编辑绑定参数' : '绑定知识库'"
      width="480px"
    >
      <div class="flex flex-col gap-4">
        <div>
          <div class="mb-1 text-sm">知识库<span class="text-red-500">*</span></div>
          <Select
            v-model:value="bindKnowledgeId"
            class="w-full"
            placeholder="请选择知识库"
            show-search
            :disabled="isEditingKnowledgeBind"
            :options="
              knowledgeOptions.map((item) => ({
                label: item.name,
                value: item.id,
              }))
            "
          />
        </div>
        <div>
          <div class="mb-1 text-sm">召回数量 topK</div>
          <InputNumber
            v-model:value="bindKnowledgeTopK"
            class="w-full"
            :min="1"
            placeholder="留空取默认值（5）"
          />
        </div>
        <div>
          <div class="mb-1 text-sm">相似度阈值</div>
          <InputNumber
            v-model:value="bindKnowledgeSimilarityThreshold"
            class="w-full"
            :min="0"
            :step="0.01"
            placeholder="留空表示不过滤"
          />
        </div>
      </div>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="knowledgeSaving" @click="bindKnowledgeOpen = false"
            >取消</Button
          >
          <Button
            :loading="knowledgeSaving"
            type="primary"
            @click="submitBindKnowledge"
          >
            确定
          </Button>
        </Space>
      </template>
    </Drawer>
</template>
