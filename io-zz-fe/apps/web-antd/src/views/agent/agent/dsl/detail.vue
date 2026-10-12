<script setup lang="ts">
import type { AgentDslDTO, AgentDslFeature, AgentDslOptionGroups } from '#/api';

import { computed, ref, watch } from 'vue';

import {
  Avatar,
  Col,
  Divider,
  Row,
  Spin,
  Table,
  Tag,
  message,
} from 'ant-design-vue';

import {
  getAgentDslDetailApi,
  getAgentDslWebOptions,
  getKnowledgeListApi,
  getSkillListApi,
  resolveFeatures,
} from '#/api';
import SequentialDetail from './sequential/detail.vue';
import FlowDetail from './flow/detail.vue';
import ParallelDetail from './parallel/detail.vue';
import LlmRoutingDetail from './llm_routing/detail.vue';
import SupervisorDetail from './supervisor/detail.vue';
import LoopDetail from './loop/detail.vue';
import A2ADetail from './a2a/detail.vue';
import ReactDetail from './react/detail.vue';
import HarnessDetail from './harness/detail.vue';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{ id?: number }>();

const loading = ref(false);
const detailData = ref<null | AgentDslDTO>(null);
const options = ref<AgentDslOptionGroups>({
  types: [],
  saverTypes: [],
  features: [],
  toolTypes: [],
  statuses: [],
});
/** skillId → 技能名称（详情技能列表反查名称） */
const skillNameMap = ref<Map<number, string>>(new Map());
/** knowledgeId → 知识库名称（详情知识库列表反查名称） */
const knowledgeNameMap = ref<Map<number, string>>(new Map());

const enabledFeatures = computed<AgentDslFeature[]>(() =>
  resolveFeatures(detailData.value),
);

/** 各类型 → 专属详情组件（每种类型一个独立页面，含 REACT） */
const detailComponentMap = {
  REACT: ReactDetail,
  SEQUENTIAL: SequentialDetail,
  FLOW: FlowDetail,
  PARALLEL: ParallelDetail,
  LLM_ROUTING: LlmRoutingDetail,
  SUPERVISOR: SupervisorDetail,
  LOOP: LoopDetail,
  A2A: A2ADetail,
  HARNESS: HarnessDetail,
} as const;

const currentDetailComponent = computed(() => {
  const type = detailData.value?.type;
  if (!type) {
    return null;
  }
  return detailComponentMap[type as keyof typeof detailComponentMap] ?? null;
});

function featureName(feature: AgentDslFeature) {
  return (
    options.value.features.find((item) => item.code === feature)?.name ??
    feature
  );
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
    const map = new Map<number, string>();
    for (const item of list) {
      if (item.id !== null && item.id !== undefined) {
        map.set(item.id, item.name ?? '-');
      }
    }
    skillNameMap.value = map;
  } catch {
    skillNameMap.value = new Map();
  }
}

async function loadKnowledge() {
  try {
    const list = await getKnowledgeListApi();
    const map = new Map<number, string>();
    for (const item of list) {
      if (item.id !== null && item.id !== undefined) {
        map.set(item.id, item.name ?? '-');
      }
    }
    knowledgeNameMap.value = map;
  } catch {
    knowledgeNameMap.value = new Map();
  }
}

async function loadDetail() {
  if (!props.id) {
    detailData.value = null;
    return;
  }
  loading.value = true;
  try {
    detailData.value = await getAgentDslDetailApi(props.id);
  } catch {
    message.error('加载详情失败');
    detailData.value = null;
  } finally {
    loading.value = false;
  }
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined) {
      detailData.value = null;
      return;
    }
    await Promise.all([loadOptions(), loadSkills(), loadKnowledge()]);
    await loadDetail();
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <Row :gutter="24">
        <!-- 左栏：基本信息 -->
        <Col :md="9" :xs="24">
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">基本信息</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">编码</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.code || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">名称</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.name || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">类型</div>
              <div class="mt-1 break-all text-sm">
                {{
                  options.types.find((item) => item.code === detailData?.type)
                    ?.name ||
                  detailData?.type ||
                  '-'
                }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">状态</div>
              <div class="mt-1">
                <Tag
                  :color="
                    detailData.status === 'ENABLE' ? 'success' : 'default'
                  "
                >
                  {{
                    options.statuses.find(
                      (item) => item.code === detailData?.status,
                    )?.name ||
                    detailData?.status ||
                    '-'
                  }}
                </Tag>
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">记忆存储</div>
              <div class="mt-1 break-all text-sm">
                {{
                  options.saverTypes.find(
                    (item) => item.code === detailData?.saverType,
                  )?.name ||
                  detailData?.saverType ||
                  '-'
                }}
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">简介</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.description || '-' }}
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">头像</div>
              <div class="mt-1">
                <Avatar :size="56" :src="detailData.avatar || undefined" />
              </div>
            </div>
          </div>
        </Col>

        <!-- 右栏：扩展信息（特性 + 类型私有配置） -->
        <Col :md="15" :xs="24">
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">扩展信息</span>
          </div>

          <!-- 特性 -->
          <div class="mb-4">
            <div class="mb-1 text-xs text-muted-foreground">特性</div>
            <div
              v-if="enabledFeatures.length && options.features.length"
              class="flex flex-wrap items-center gap-2"
            >
              <Tag
                v-for="feature in enabledFeatures"
                :key="feature"
                color="blue"
              >
                {{ featureName(feature) }}
              </Tag>
            </div>
            <div v-else class="text-sm text-muted-foreground">-</div>
          </div>

          <!-- 类型私有配置：各类型由专属详情组件展示 -->
          <Divider v-if="detailData.config" orientation="left">类型配置</Divider>
          <component
            :is="currentDetailComponent"
            v-if="currentDetailComponent"
            :config="detailData.config"
          />
        </Col>
      </Row>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 技能列表 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">技能列表</span>
        </div>
        <Table
          v-if="detailData.skills?.length"
          :columns="[
            { title: '技能', dataIndex: 'skillId', key: 'skillId' },
            {
              title: '优先级',
              dataIndex: 'priority',
              key: 'priority',
              width: 100,
            },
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
          </template>
        </Table>
        <div v-else class="text-sm text-muted-foreground">未挂载技能</div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 工具列表 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">工具列表</span>
        </div>
        <Table
          v-if="detailData.tools?.length"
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
          </template>
        </Table>
        <div v-else class="text-sm text-muted-foreground">未挂载工具</div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 知识库列表 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">知识库列表</span>
        </div>
        <Table
          v-if="detailData.knowledges?.length"
          :columns="[
            { title: '知识库', dataIndex: 'knowledgeId', key: 'knowledgeId' },
            { title: '编码', dataIndex: 'knowledgeCode', key: 'knowledgeCode' },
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
          </template>
        </Table>
        <div v-else class="text-sm text-muted-foreground">未挂载知识库</div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 系统信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.creator || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.modifier || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </div>
    <div v-else-if="!loading" class="text-sm text-muted-foreground">
      暂无数据
    </div>
  </Spin>
</template>
