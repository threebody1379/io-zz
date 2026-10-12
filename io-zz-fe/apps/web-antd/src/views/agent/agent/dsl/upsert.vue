<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AgentDslDTO,
  AgentDslFeature,
  AgentDslOptionGroups,
  AgentDslSaverType,
  AgentDslType,
  AgentDslUpsertParams,
  EnableStatus,
  OssUploadResp,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Avatar,
  Button,
  Checkbox,
  Col,
  Divider,
  Form,
  Input,
  message,
  Modal,
  Row,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  AGENT_DSL_FEATURE_MASK,
  getAgentDslDetailApi,
  getAgentDslWebOptions,
  resolveFeatures,
  upsertAgentDslApi,
} from '#/api';
import CropBackendUploader from '#/components/uploader/CropBackendUploader.vue';

import ReActUpsert from './react/upsert.vue';
import SequentialUpsert from './sequential/upsert.vue';
import FlowUpsert from './flow/upsert.vue';
import ParallelUpsert from './parallel/upsert.vue';
import LlmRoutingUpsert from './llm_routing/upsert.vue';
import SupervisorUpsert from './supervisor/upsert.vue';
import LoopUpsert from './loop/upsert.vue';
import A2AUpsert from './a2a/upsert.vue';
import HarnessUpsert from './harness/upsert.vue';

/**
 * 智能体新增/修改表单（左右两栏）
 * @description 左栏「基本信息」收集与各类型无关的公共字段（名称/类型/状态/记忆存储/简介/头像）；
 * 右栏「扩展信息」收集特性开关与类型私有配置——模型相关参数（系统提示词/供应商/模型/
 * 温度/topP 等）已下沉为类型私有配置 config，由 ./<type>/upsert.vue 子组件按左栏所选
 * 类型渲染并回传（后续每新增一种类型只需加一个子组件）。
 * 两栏同属一个 Form 实例，统一校验；类型配置子组件为独立 Form，由父级聚合校验结果。
 */

const props = defineProps<{
  /** 编辑时 ID，新增不传 */
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();

/** 类型配置子组件引用（用于校验并取回 config），按类型动态切换 */
const typeConfigRef = ref<any>(null);

/** 智能体类型 → 专属配置表单组件（每种类型一个独立页面，参考 react 实现） */
const typeUpsertComponentMap = {
  REACT: ReActUpsert,
  SEQUENTIAL: SequentialUpsert,
  FLOW: FlowUpsert,
  PARALLEL: ParallelUpsert,
  LLM_ROUTING: LlmRoutingUpsert,
  SUPERVISOR: SupervisorUpsert,
  LOOP: LoopUpsert,
  A2A: A2AUpsert,
  HARNESS: HarnessUpsert,
} as const;

const currentTypeUpsert = computed(() =>
  editForm.type ? typeUpsertComponentMap[editForm.type] : null,
);

const editForm = reactive<{
  avatar?: string;
  config: Record<string, unknown> | null;
  description?: string;
  enabledFeatures: AgentDslFeature[];
  id?: number;
  name?: string;
  saverType?: AgentDslSaverType;
  status?: EnableStatus;
  type?: AgentDslType;
}>({
  avatar: '',
  config: null,
  description: '',
  enabledFeatures: [],
  id: undefined,
  name: '',
  saverType: undefined,
  status: 'ENABLE',
  type: undefined,
});

const agentOptions = ref<AgentDslOptionGroups>({
  types: [],
  saverTypes: [],
  features: [],
  toolTypes: [],
  statuses: [],
});

const featureOptions = ref<WebOption[]>([]);

/** 头像上传弹窗（不指定 OSS 桶，由后端默认处理） */
const avatarUploadOpen = ref(false);

/** 类型中文名（用于分隔标题与提示） */
const typeText = computed(
  () =>
    agentOptions.value.types.find((item) => item.code === editForm.type)
      ?.name ??
    editForm.type ??
    '',
);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入智能体名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择智能体类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.type = undefined;
  editForm.description = '';
  editForm.avatar = '';
  editForm.config = null;
  editForm.saverType = undefined;
  editForm.status = 'ENABLE';
  editForm.enabledFeatures = [];
}

/** 切换类型时清空私有配置（各类型配置结构不同，不可复用） */
function onTypeChange() {
  editForm.config = null;
}

/**
 * 头像上传成功：取后端返回的访问 URL 回填表单
 * @description 未取到地址时保持原头像不变（参考 _core/profile/base-setting.vue）
 */
function handleAvatarUploaded(resp: OssUploadResp) {
  const url = resp?.url?.trim();
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  editForm.avatar = url;
  avatarUploadOpen.value = false;
}

async function loadCatalogs() {
  try {
    agentOptions.value = await getAgentDslWebOptions();
  } catch {
    agentOptions.value = {
      types: [],
      saverTypes: [],
      features: [],
      toolTypes: [],
      statuses: [],
    };
  }
  // 特性仅来自 web-options，不返回则不展示
  featureOptions.value = agentOptions.value.features;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value =
      id !== undefined && Number.isInteger(id) && (id as number) > 0;
    resetForm();
    await loadCatalogs();
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail: AgentDslDTO = await getAgentDslDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.type = detail.type;
      editForm.description = detail.description ?? '';
      editForm.avatar = detail.avatar ?? '';
      editForm.config = detail.config ?? null;
      editForm.saverType = detail.saverType;
      editForm.status = detail.status ?? 'ENABLE';
      if (featureOptions.value.length > 0) {
        editForm.enabledFeatures = resolveFeatures(detail);
      }
    } catch {
      message.error('智能体详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 校验并取回当前类型的私有配置（由对应类型子组件负责） */
async function collectTypeConfig(): Promise<
  false | null | Record<string, unknown>
> {
  if (!editForm.type || !typeConfigRef.value) {
    return null;
  }
  const valid = await typeConfigRef.value.validate();
  if (!valid) {
    return false;
  }
  return typeConfigRef.value.getConfig();
}

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }

  const typeConfig = await collectTypeConfig();
  if (typeConfig === false) {
    return false;
  }

  const allFeatures = Object.keys(AGENT_DSL_FEATURE_MASK) as AgentDslFeature[];
  const enabledSet = new Set(editForm.enabledFeatures);
  const disabledFeatures = allFeatures.filter(
    (feature) => !enabledSet.has(feature),
  );

  saving.value = true;
  try {
    const params: AgentDslUpsertParams = {
      name: (editForm.name ?? '').trim(),
      type: editForm.type as AgentDslType,
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      config: typeConfig,
    };
    // 特性仅当 web-options 返回 features 时提交
    if (featureOptions.value.length > 0) {
      params.enabledFeatures = editForm.enabledFeatures;
      params.disabledFeatures = disabledFeatures;
    }
    if (editForm.id) {
      params.id = editForm.id;
    }
    if (editForm.description?.trim()) {
      params.description = editForm.description.trim();
    }
    if (editForm.avatar?.trim()) {
      params.avatar = editForm.avatar.trim();
    }
    if (editForm.saverType) {
      params.saverType = editForm.saverType;
    }

    await upsertAgentDslApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="editFormRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Row :gutter="24">
        <!-- 左栏：基本信息（收窄，右侧扩展信息占更宽） -->
        <Col :md="9" :xs="24">
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">基本信息</span>
          </div>
          <Form.Item label="名称" name="name">
            <Input
              v-model:value="editForm.name"
              placeholder="如 智能客服助手"
            />
          </Form.Item>
          <Form.Item label="类型" name="type">
            <Select
              v-model:value="editForm.type"
              placeholder="请选择智能体类型"
              :disabled="isEdit"
              :options="
                agentOptions.types.map((item) => ({
                  label: item.name,
                  value: item.code,
                }))
              "
              @change="onTypeChange"
            />
          </Form.Item>
          <Form.Item label="状态" name="status">
            <Select
              v-model:value="editForm.status"
              placeholder="请选择状态"
              :options="
                agentOptions.statuses.map((item) => ({
                  label: item.name,
                  value: item.code,
                }))
              "
            />
          </Form.Item>
          <Form.Item label="记忆存储" name="saverType">
            <Select
              v-model:value="editForm.saverType"
              allow-clear
              placeholder="请选择会话记忆存储介质"
              :options="
                agentOptions.saverTypes.map((item) => ({
                  label: item.name,
                  value: item.code,
                }))
              "
            />
          </Form.Item>
          <Form.Item label="简介" name="description">
            <Input.TextArea
              v-model:value="editForm.description"
              :auto-size="{ minRows: 2, maxRows: 4 }"
              placeholder="一句话对外描述"
            />
          </Form.Item>
          <Form.Item
            label="头像"
            name="avatar"
            extra="上传后获得访问地址，保存时提交"
          >
            <div class="flex items-center gap-3">
              <Avatar :size="56" :src="editForm.avatar || undefined" />
              <Button size="small" @click="avatarUploadOpen = true">
                更换头像
              </Button>
              <Button
                v-if="editForm.avatar"
                danger
                size="small"
                type="link"
                @click="editForm.avatar = ''"
              >
                移除
              </Button>
            </div>
          </Form.Item>
        </Col>

        <!-- 右栏：扩展信息（特性 + 类型私有配置） -->
        <Col :md="15" :xs="24">
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">扩展信息</span>
          </div>
          <Form.Item
            v-if="featureOptions.length"
            label="特性"
            name="enabledFeatures"
          >
            <Checkbox.Group
              v-model:value="editForm.enabledFeatures"
              class="flex flex-col gap-1"
            >
              <Checkbox
                v-for="item in featureOptions"
                :key="item.code"
                :value="item.code"
              >
                {{ item.name }}
              </Checkbox>
            </Checkbox.Group>
          </Form.Item>

          <!-- 类型私有配置：REACT 用富交互表单，其余类型由通用表单按 web-options 动态渲染 -->
          <Divider v-if="editForm.type" orientation="left">
            {{ typeText }}配置
          </Divider>
          <component
            :is="currentTypeUpsert"
            v-if="currentTypeUpsert"
            ref="typeConfigRef"
            :config="editForm.config"
          />
          <Alert
            v-else
            show-icon
            type="info"
            message="请先在左侧选择智能体类型，再配置该类型的扩展参数"
          />
        </Col>
      </Row>
    </Form>

    <!-- 头像上传：复用通用上传组件，成功后回填访问 URL -->
    <Modal
      v-model:open="avatarUploadOpen"
      :footer="null"
      destroy-on-close
      title="更换头像"
      width="620px"
    >
      <!-- 选择图片后先按 1:1 裁剪，裁剪结果再上传；未指定 OSS 桶时由后端默认处理 -->
      <CropBackendUploader
        allow-no-bucket
        biz-type="avatar"
        crop-aspect-ratio="1:1"
        @success="handleAvatarUploaded"
      />
    </Modal>
  </Spin>
</template>
