<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AppDTO,
  DictDTO,
  DictStatus,
  DictType,
  DictUpsertParams,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  message,
  Radio,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getAppListApi,
  getDictDetailApi,
  getDictStatusOptions,
  getDictTypeOptions,
  upsertDictApi,
} from '#/api';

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

const trimText = (value?: string) => value?.trim() || undefined;

const editForm = reactive<{
  appId?: number;
  code?: string;
  id?: number;
  name?: string;
  remark?: string;
  status?: DictStatus;
  type?: DictType;
}>({
  appId: undefined,
  code: '',
  id: undefined,
  name: '',
  remark: '',
  status: 'ENABLE',
  type: 'LIST',
});

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  appId: isAppConfig.value
    ? [{ required: true, message: '请选择应用', trigger: 'change' }]
    : [],
  code: [{ required: true, message: '请输入字典编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入字典名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择结构类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
}));

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** ---------- 是否 app配置：选中应用后以其 code / name 作为字典编码与名称 ---------- */
const isAppConfig = ref(false);
const appLoading = ref(false);
const appList = ref<AppDTO[]>([]);
const appOptions = ref<{ label: string; value: number }[]>([]);
/** 最近一次由应用回填的编码/名称，关闭 app 配置时用于判断是否需清空 */
const appliedApp = ref<{ code?: string; name?: string }>({});

const APP_CONFIG_OPTIONS = [
  { label: '是', value: true },
  { label: '否', value: false },
];

/** 加载应用列表（POST /iam/app/list，全量返回） */
async function loadAppOptions() {
  appLoading.value = true;
  try {
    const list = await getAppListApi();
    const apps: AppDTO[] = Array.isArray(list) ? list : [];
    appList.value = apps;
    appOptions.value = apps.map((item) => ({
      label: `${item.name}（${item.code}）`,
      value: item.id as number,
    }));
  } catch {
    appList.value = [];
    appOptions.value = [];
  } finally {
    appLoading.value = false;
  }
}

/** 选中应用：以其编码作为字典编码、名称作为字典名称 */
function applyAppToForm(id?: number) {
  const app = appList.value.find((item) => item.id === id);
  if (!app) {
    return;
  }
  editForm.code = app.code ?? '';
  editForm.name = app.name ?? '';
  appliedApp.value = { code: editForm.code, name: editForm.name };
  editFormRef.value?.clearValidate(['code', 'name']);
}

watch(
  () => editForm.appId,
  (id) => {
    if (isAppConfig.value) {
      applyAppToForm(id);
    }
  },
);

watch(isAppConfig, async (val) => {
  if (!val) {
    // 关闭时清掉由应用回填的编码/名称（用户手工改过则保留）
    editForm.appId = undefined;
    if (editForm.code && editForm.code === appliedApp.value.code) {
      editForm.code = '';
    }
    if (editForm.name && editForm.name === appliedApp.value.name) {
      editForm.name = '';
    }
    appliedApp.value = {};
    return;
  }
  if (!appOptions.value.length) {
    await loadAppOptions();
  }
});

function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.name = '';
  editForm.type = 'LIST';
  editForm.status = 'ENABLE';
  editForm.remark = '';
  editForm.appId = undefined;
  isAppConfig.value = false;
  appliedApp.value = {};
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail: DictDTO = await getDictDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code ?? '';
      editForm.name = detail.name ?? '';
      editForm.type = detail.type ?? 'LIST';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.remark = detail.remark ?? '';
    } catch {
      message.error('字典详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return false;
  }
  saving.value = true;
  try {
    const params: DictUpsertParams = {
      code: trimText(editForm.code) ?? '',
      name: trimText(editForm.name) ?? '',
      type: editForm.type as DictType,
      status: editForm.status as DictStatus,
      remark: trimText(editForm.remark),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertDictApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });

onMounted(() => {
  getDictTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getDictStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="字典说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>字典编码全局唯一，业务侧按编码引用字典取值，创建后不可修改。</li>
          <li>
            <b>结构类型</b>决定取值形态：<b>列表（LIST）</b>为平铺取值；
            <b>树形（TREE）</b>取值通过父级组织层级。
          </li>
          <li>
            带归属（后端服务 / 前端服务）的服务级配置请在
            <b>服务配置</b>中维护，本页只维护公共业务字典。
          </li>
          <li>
            水位（watermark）由系统维护：每次其下取值变更 +1，无需手工填写。
          </li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 7 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <Form.Item
        label="是否 app配置"
        extra="开启后从应用列表选择，自动以应用编码作为字典编码、应用名称作为字典名称"
      >
        <Radio.Group
          v-model:value="isAppConfig"
          :options="APP_CONFIG_OPTIONS"
          option-type="button"
          button-style="solid"
        />
      </Form.Item>
      <Form.Item v-if="isAppConfig" label="应用配置" name="appId">
        <Select
          v-model:value="editForm.appId"
          :loading="appLoading"
          :options="appOptions"
          allow-clear
          placeholder="请选择应用"
          show-search
          option-filter-prop="label"
        />
      </Form.Item>
      <Form.Item label="字典编码" name="code" extra="编码唯一且创建后不可修改">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit || isAppConfig"
          allow-clear
          placeholder="唯一编码，如 user_status"
        />
      </Form.Item>
      <Form.Item label="字典名称" name="name">
        <Input
          v-model:value="editForm.name"
          allow-clear
          placeholder="如：用户状态"
        />
      </Form.Item>
      <Form.Item
        label="结构类型"
        name="type"
        extra="列表：取值平铺；树形：取值按父级组织层级"
      >
        <Select
          v-model:value="editForm.type"
          placeholder="请选择结构类型"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input.TextArea
          v-model:value="editForm.remark"
          :rows="3"
          :maxlength="200"
          allow-clear
          placeholder="选填"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
