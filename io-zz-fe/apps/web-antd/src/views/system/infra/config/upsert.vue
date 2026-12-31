<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  ConfigDTO,
  ConfigStatus,
  ConfigType,
  ConfigUpsertParams,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getConfigDetailApi,
  getConfigStatusOptions,
  getConfigTypeOptions,
  getFoundationOwnerOptionsApi,
  upsertConfigApi,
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
  id?: number;
  remark?: string;
  servername?: string;
  status?: ConfigStatus;
  type?: ConfigType;
}>({
  id: undefined,
  remark: '',
  // 后端服务名：从注册中心服务列表选择，全局唯一、创建后不可修改
  servername: undefined,
  status: 'ENABLE',
  type: 'LIST',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  servername: [
    {
      validator: (_rule: RuleObject, value?: string) => {
        const servername = trimText(value);
        if (!servername) {
          return Promise.reject(new Error('请选择后端服务'));
        }
        if (
          ownerOptions.value.length > 0 &&
          !ownerOptions.value.some((item) => item.code === servername)
        ) {
          return Promise.reject(new Error('请从后端服务列表中选择服务'));
        }
        return Promise.resolve();
      },
      trigger: ['blur', 'change'],
    },
  ],
  type: [{ required: true, message: '请选择结构类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
/** 后端服务列表（POST /be/server/list） */
const ownerOptions = ref<WebOption[]>([]);
const ownerLoading = ref(false);

/**
 * 后端归属的服务名下选项：编辑时若原服务已下线（不在注册中心列表中），
 * 保留原值并追加到选项末尾，避免回显丢失
 */
const servernameOptions = computed<WebOption[]>(() => {
  const value = trimText(editForm.servername);
  if (!value || ownerOptions.value.some((item) => item.code === value)) {
    return ownerOptions.value;
  }
  return [...ownerOptions.value, { code: value, name: `${value}（已下线）` }];
});

function resetForm() {
  editForm.id = undefined;
  editForm.servername = undefined;
  editForm.type = 'LIST';
  editForm.status = 'ENABLE';
  editForm.remark = '';
}

/** 加载注册中心服务名列表作为后端服务下拉选项（失败时保留空列表，不阻断表单） */
async function loadOwnerOptions() {
  ownerLoading.value = true;
  try {
    const list = await getFoundationOwnerOptionsApi();
    ownerOptions.value = list;
    if (!list.length) {
      message.warning('未获取到可用后端服务列表');
    }
  } catch {
    message.error('后端服务列表加载失败');
  } finally {
    ownerLoading.value = false;
  }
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
      const detail: ConfigDTO = await getConfigDetailApi(id as number);
      editForm.id = detail.id;
      editForm.servername = detail.servername ?? undefined;
      editForm.type = detail.type ?? 'LIST';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.remark = detail.remark ?? '';
    } catch {
      message.error('配置详情加载失败');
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
    const params: ConfigUpsertParams = {
      servername: trimText(editForm.servername) ?? '',
      type: editForm.type as ConfigType,
      status: editForm.status as ConfigStatus,
      remark: trimText(editForm.remark),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertConfigApi(params);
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
  getConfigTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getConfigStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  loadOwnerOptions();
});
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="服务配置说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>
            本配置为<b>后端系统参数</b>：<b>服务名称</b>从注册中心后端服务列表选择，
            业务服务按自身服务名拉取本服务配置。
          </li>
          <li>服务名全局唯一，创建后不可修改。</li>
          <li>
            <b>结构类型</b>决定配置项形态：<b>列表（LIST）</b>为平铺配置项；
            <b>树形（TREE）</b>配置项按父级组织层级。
          </li>
          <li>水位（watermark）由系统维护：每次其下配置项变更 +1，无需手工填写。</li>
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
        label="服务名称"
        name="servername"
        extra="后端服务名；仅可从注册中心服务列表中选择，服务下线时原值保留展示"
      >
        <Select
          v-model:value="editForm.servername"
          placeholder="请选择后端服务"
          :disabled="isEdit"
          :loading="ownerLoading"
          :options="servernameOptions.map((item) => ({ label: item.name, value: item.code }))"
          show-search
        />
      </Form.Item>
      <Form.Item
        label="结构类型"
        name="type"
        extra="列表：配置项平铺；树形：配置项按父级组织层级"
      >
        <Select
          v-model:value="editForm.type"
          placeholder="请选择结构类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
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
