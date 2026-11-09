<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AgreementFeature,
  AgreementScene,
  AppDTO,
  EnableStatus,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Checkbox,
  Form,
  Input,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getAgreementDetailApi,
  getAgreementFeatureOptions,
  getAgreementSceneOptions,
  getAgreementStatusOptions,
  getAppListApi,
  upsertAgreementApi,
} from '#/api';
import RichTextEditor from '#/components/rich-text/RichTextEditor.vue';

const props = defineProps<{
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
const editForm = reactive<{
  appIds: number[];
  code: string;
  content: string;
  features: AgreementFeature[];
  id?: number;
  name: string;
  scene?: AgreementScene;
  status?: EnableStatus;
  version: string;
}>({
  appIds: [],
  code: '',
  content: '',
  features: [],
  id: undefined,
  name: '',
  scene: undefined,
  status: 'ENABLE',
  version: '',
});

/** 编辑态的原有特性，提交时按增量开关语义计算差值 */
const originalFeatures = ref<AgreementFeature[]>([]);

const sceneOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const appOptions = ref<{ label: string; value: number }[]>([]);

const featureSelectOptions = computed(() =>
  featureOptions.value.map((item) => ({ label: item.name, value: item.code })),
);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入协议编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入协议名称', trigger: 'blur' }],
  version: [{ required: true, message: '请输入协议版本', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.name = '';
  editForm.content = '';
  editForm.version = '';
  editForm.scene = undefined;
  editForm.appIds = [];
  editForm.status = 'ENABLE';
  editForm.features = [];
  originalFeatures.value = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getAgreementDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code;
      editForm.name = detail.name;
      editForm.content = detail.content ?? '';
      editForm.version = detail.version;
      editForm.scene = detail.scene ?? undefined;
      editForm.appIds = [...(detail.appIds ?? [])];
      editForm.status = detail.status ?? 'ENABLE';
      originalFeatures.value = [...(detail.features ?? [])];
      editForm.features = [...originalFeatures.value];
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 字典与应用候选并发加载，各自失败不阻塞主流程 */
Promise.all([
  getAgreementSceneOptions()
    .then((options) => {
      sceneOptions.value = options;
    })
    .catch(() => {}),
  getAgreementFeatureOptions()
    .then((options) => {
      featureOptions.value = options;
    })
    .catch(() => {}),
  getAgreementStatusOptions()
    .then((options) => {
      statusOptions.value = options;
    })
    .catch(() => {}),
  getAppListApi({})
    .then((apps: AppDTO[]) => {
      appOptions.value = apps.map((app) => ({ label: app.name, value: app.id }));
    })
    .catch(() => {
      appOptions.value = [];
    }),
]);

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
  // 富文本是自定义组件，Form.Item 无法可靠触发校验，这里手动兜底
  if (!editForm.content?.trim()) {
    message.error('请输入协议内容');
    return false;
  }
  saving.value = true;
  try {
    const enabledFeatures = editForm.features.filter(
      (item) => !originalFeatures.value.includes(item),
    );
    const disabledFeatures = originalFeatures.value.filter(
      (item) => !editForm.features.includes(item),
    );
    // 审计字段不传，由后端从登录上下文注入
    await upsertAgreementApi({
      code: editForm.code,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: editForm.name,
      content: editForm.content,
      version: editForm.version,
      // 场景创建后不可修改；新增时不选即全场景通用
      ...(editForm.scene ? { scene: editForm.scene } : {}),
      // appIds 为全量覆盖，空数组表示适用于全部应用
      appIds: [...editForm.appIds],
      status: editForm.status as EnableStatus,
      ...(enabledFeatures.length ? { enabledFeatures } : {}),
      ...(disabledFeatures.length ? { disabledFeatures } : {}),
    });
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
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="协议维护说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>协议按版本维护：升级内容请新增版本并停用旧版本，历史版本不要覆盖。</li>
          <li>协议编码、版本、适用场景创建后不可修改；同一编码下版本号唯一。</li>
          <li>不选择场景表示全场景通用；不选择应用表示适用于全部应用。</li>
          <li>「强制签署」用于登录后校验待签协议，「要求登录」控制是否允许匿名查看 / 签署。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="协议编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="如 USER / PRIVACY" />
      </Form.Item>
      <Form.Item label="协议名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入协议名称" />
      </Form.Item>
      <Form.Item label="协议版本" name="version">
        <Input v-model:value="editForm.version" :disabled="isEdit" placeholder="如 1.0.0" />
      </Form.Item>
      <Form.Item label="适用场景" name="scene">
        <Select
          v-model:value="editForm.scene"
          allow-clear
          :disabled="isEdit"
          placeholder="不选表示全场景通用"
          :options="sceneOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="适用应用" name="appIds">
        <Select
          v-model:value="editForm.appIds"
          allow-clear
          mode="multiple"
          placeholder="不选表示适用于全部应用"
          :options="appOptions"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="协议特性" name="features">
        <Checkbox.Group v-model:value="editForm.features" :options="featureSelectOptions" />
      </Form.Item>
      <Form.Item label="协议内容" name="content">
        <RichTextEditor v-model="editForm.content" biz-type="agreement" />
      </Form.Item>
    </Form>
  </Spin>
</template>
