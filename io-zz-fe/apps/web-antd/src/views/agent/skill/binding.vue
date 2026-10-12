<script setup lang="ts">
import type {
  SkillToolBindParams,
  SkillToolDTO,
  SkillToolType,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import {
  Button,
  Drawer,
  InputNumber,
  Popconfirm,
  Radio,
  Select,
  Space,
  Spin,
  Table,
  Tag,
  message,
} from 'ant-design-vue';

import {
  getInnerToolPageApi,
  getMcpServerListApi,
  getMcpToolPageApi,
  getSkillDetailApi,
  getSkillToolStatusOptions,
  getSkillToolTypeOptions,
  getToolPageApi,
  upsertSkillApi,
  upsertSkillToolApi,
} from '#/api';

/**
 * 技能绑定工具面板（嵌入抽屉使用）
 * @description 展示当前技能已绑定的工具，并可通过「绑定工具」抽屉新增绑定。
 * 可绑定的工具来源：内置工具（INNER）或 MCP 工具（MCP），与智能体一致。
 */
const props = defineProps<{
  /** 所属技能 ID（由父组件传入） */
  skillId?: number;
}>();

const loading = ref(false);
const tools = ref<SkillToolDTO[]>([]);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function typeText(type?: string) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: string) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/* ----------------------------- 选项数据 ----------------------------- */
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

/* ----------------------------- 已绑定工具 ----------------------------- */
async function loadTools() {
  const id = props.skillId;
  if (id === undefined || !Number.isInteger(id) || id <= 0) {
    tools.value = [];
    return;
  }
  loading.value = true;
  try {
    const detail = await getSkillDetailApi(id, true);
    tools.value = detail.tools ?? [];
  } catch {
    tools.value = [];
  } finally {
    loading.value = false;
  }
}

getSkillToolTypeOptions().then((options) => (typeOptions.value = options));
getSkillToolStatusOptions().then((options) => (statusOptions.value = options));

watch(() => props.skillId, () => loadTools(), { immediate: true });

/* ----------------------------- 绑定工具 ----------------------------- */
const bindOpen = ref(false);
const saving = ref(false);
const bindType = ref<SkillToolType>('INNER');
const bindInnerName = ref<string>();
const bindServerId = ref<number>();
const bindToolId = ref<number>();
const bindCustomToolId = ref<number>();
const bindPriority = ref<number>();

function resetBind() {
  bindType.value = 'INNER';
  bindInnerName.value = undefined;
  bindServerId.value = undefined;
  bindToolId.value = undefined;
  bindCustomToolId.value = undefined;
  bindPriority.value = undefined;
  mcpTools.value = [];
}

function openBind() {
  resetBind();
  void loadInnerTools();
  void loadMcpServers();
  void loadCustomTools();
  bindOpen.value = true;
}

watch(bindType, () => {
  bindInnerName.value = undefined;
  bindServerId.value = undefined;
  bindToolId.value = undefined;
  bindCustomToolId.value = undefined;
  mcpTools.value = [];
});

watch(bindServerId, (id) => {
  bindToolId.value = undefined;
  if (id) {
    void loadMcpTools(id);
  } else {
    mcpTools.value = [];
  }
});

async function submitBind() {
  const id = props.skillId;
  if (id === undefined || !Number.isInteger(id) || id <= 0) {
    message.error('缺少技能 ID');
    return;
  }
  const base = {
    skillId: id,
    priority: bindPriority.value,
    status: 'ENABLE' as const,
  };
  let params: SkillToolBindParams;
  if (bindType.value === 'INNER') {
    if (!bindInnerName.value) {
      message.warning('请选择内置工具');
      return;
    }
    params = { ...base, type: 'INNER', toolName: bindInnerName.value };
  } else if (bindType.value === 'TOOL') {
    if (!bindCustomToolId.value) {
      message.warning('请选择自定义工具');
      return;
    }
    const tool = customTools.value.find((t) => t.id === bindCustomToolId.value);
    params = {
      ...base,
      type: 'TOOL',
      toolName: tool?.name ?? '',
      toolId: bindCustomToolId.value,
    };
  } else if (bindType.value === 'MCP') {
    if (!bindToolId.value) {
      message.warning('请选择 MCP 工具');
      return;
    }
    const tool = mcpTools.value.find((t) => t.id === bindToolId.value);
    params = {
      ...base,
      type: 'MCP',
      toolName: tool?.name ?? '',
      mcpToolId: bindToolId.value,
    };
  } else {
    message.warning('请选择工具来源');
    return;
  }
  saving.value = true;
  try {
    await upsertSkillToolApi(params);
    message.success('绑定工具成功');
    bindOpen.value = false;
    await loadTools();
  } catch {
    message.error('绑定工具失败');
  } finally {
    saving.value = false;
  }
}

/* ----------------------------- 解除绑定 ----------------------------- */
const unbinding = ref(false);

/** 解除工具绑定（按关联 id 走 /skill/upsert 的 disableTools） */
async function unbindTool(relationId?: number) {
  const id = props.skillId;
  if (id === undefined || !Number.isInteger(id) || id <= 0) {
    message.error('缺少技能 ID');
    return;
  }
  if (relationId === undefined) {
    return;
  }
  unbinding.value = true;
  try {
    await upsertSkillApi({ disableTools: [relationId], id });
    message.success('解除工具绑定成功');
    await loadTools();
  } catch {
    message.error('解除工具绑定失败');
  } finally {
    unbinding.value = false;
  }
}
</script>

<template>
  <div>
    <div class="mb-3 flex items-center justify-between">
      <span class="text-sm text-muted-foreground">共 {{ tools.length }} 个工具</span>
      <Space>
        <Button size="small" type="primary" @click="openBind">绑定工具</Button>
        <Button size="small" @click="loadTools">刷新</Button>
      </Space>
    </div>

    <Spin :spinning="loading">
      <Table
        v-if="tools.length"
        :columns="[
          { title: '来源', dataIndex: 'type', key: 'type', width: 120 },
          { title: '工具名', dataIndex: 'toolName', key: 'toolName' },
          { title: '优先级', dataIndex: 'priority', key: 'priority', width: 100 },
          { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
          { title: '操作', key: 'operation', width: 90 },
        ]"
        :data-source="tools"
        :pagination="false"
        row-key="id"
        size="small"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText((record as SkillToolDTO).type) }}
          </template>
          <template v-else-if="column.key === 'priority'">
            {{ (record as SkillToolDTO).priority ?? '-' }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag
              :color="
                (record as SkillToolDTO).status === 'ENABLE'
                  ? 'success'
                  : 'default'
              "
            >
              {{ statusText((record as SkillToolDTO).status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'operation'">
            <Popconfirm
              title="确认解除该工具绑定？"
              :ok-button-props="{ loading: unbinding }"
              @confirm="unbindTool((record as SkillToolDTO).id)"
            >
              <Button danger size="small" type="link">解除</Button>
            </Popconfirm>
          </template>
        </template>
      </Table>
      <div v-else class="text-sm text-muted-foreground">未绑定工具</div>
    </Spin>

    <!-- 绑定工具抽屉 -->
    <Drawer
      v-model:open="bindOpen"
      placement="right"
      title="绑定工具"
      width="480px"
    >
      <div class="flex flex-col gap-4">
        <div>
          <div class="mb-1 text-sm">工具来源<span class="text-red-500">*</span></div>
          <Radio.Group v-model:value="bindType">
            <Radio value="INNER">内置工具</Radio>
            <Radio value="MCP">MCP 工具</Radio>
            <Radio value="TOOL">自定义工具</Radio>
          </Radio.Group>
        </div>

        <!-- 内置工具 -->
        <template v-if="bindType === 'INNER'">
          <div>
            <div class="mb-1 text-sm">内置工具<span class="text-red-500">*</span></div>
            <Select
              v-model:value="bindInnerName"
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
        <template v-else-if="bindType === 'TOOL'">
          <div>
            <div class="mb-1 text-sm">自定义工具<span class="text-red-500">*</span></div>
            <Select
              v-model:value="bindCustomToolId"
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
              v-model:value="bindServerId"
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
              v-model:value="bindToolId"
              class="w-full"
              placeholder="请选择具体工具"
              :disabled="!bindServerId"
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
            v-model:value="bindPriority"
            class="w-full"
            :min="0"
            placeholder="越小越优先，可空"
          />
        </div>
      </div>
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="saving" @click="bindOpen = false">取消</Button>
          <Button :loading="saving" type="primary" @click="submitBind">
            确定
          </Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
