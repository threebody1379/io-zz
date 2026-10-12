<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EmailProviderConfig,
  EmailProviderUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getEmailProviderBeanOptions,
  getEmailProviderDetailApi,
  upsertEmailProviderApi,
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
  bean?: string;
  code?: string;
  displayName?: string;
  host?: string;
  id?: number;
  name?: string;
  password?: string;
  port?: number;
  properties: { key: string; value: string }[];
  username?: string;
}>({
  name: '',
  code: '',
  bean: undefined,
  host: '',
  port: 25,
  username: '',
  password: '',
  displayName: '',
  properties: [],
});

/** 编辑模式下的原始配置（password 留空时用于保留原值，避免被整体覆盖清空） */
const originConfig = ref<Record<string, unknown>>({});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入配置名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入供应商编码', trigger: 'blur' }],
  bean: [{ required: true, message: '请选择发送方式', trigger: 'change' }],
  host: [{ required: true, message: '请输入 SMTP 主机', trigger: 'blur' }],
};

const beanOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.bean = undefined;
  editForm.host = '';
  editForm.port = 25;
  editForm.username = '';
  editForm.password = '';
  editForm.displayName = '';
  editForm.properties = [];
  originConfig.value = {};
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
      const detail = await getEmailProviderDetailApi(id as number);
      const config = (detail.config ?? {}) as Record<string, unknown>;
      originConfig.value = config;
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.bean = detail.bean;
      editForm.host = (config.host as string) ?? '';
      editForm.port = (config.port as number) ?? 25;
      editForm.username = (config.username as string) ?? '';
      // 密码为敏感字段：不回填明文，留空表示保持不变
      editForm.password = '';
      editForm.displayName = (config.displayName as string) ?? '';
      const propsMap = (config.properties as Record<string, string>) ?? {};
      editForm.properties = Object.entries(propsMap).map(([key, value]) => ({
        key,
        value,
      }));
    } catch {
      message.error('供应商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 是否为默认发送方式（SMTP 实现，用于展示对应配置项说明） */
const isDefaultBean = computed(() => editForm.bean === 'defaultProvider');

getEmailProviderBeanOptions().then((options) => {
  beanOptions.value = options;
});

function addProperty() {
  editForm.properties.push({ key: '', value: '' });
}

function removeProperty(index: number) {
  editForm.properties.splice(index, 1);
}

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
    const password = trimText(editForm.password);
    // 编辑且密码留空时回填原值，避免密钥被整体覆盖丢失
    const secret =
      password ?? (isEdit.value ? (originConfig.value.password as string) : undefined);
    const properties: Record<string, string> = {};
    for (const item of editForm.properties) {
      const k = item.key?.trim();
      if (k) {
        properties[k] = item.value ?? '';
      }
    }
    const config: EmailProviderConfig = {
      host: trimText(editForm.host) ?? '',
      port: editForm.port,
      username: trimText(editForm.username) ?? '',
      displayName: trimText(editForm.displayName) ?? '',
      ...(secret ? { password: secret } : {}),
      ...(Object.keys(properties).length ? { properties } : {}),
    };
    const params: EmailProviderUpsertParams = {
      name: trimText(editForm.name) ?? '',
      code: trimText(editForm.code) ?? '',
      bean: editForm.bean as string,
      config: config as Record<string, unknown>,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertEmailProviderApi(params);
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
    <!-- 功能说明（字号下调，避免说明区抢占表单阅读重心） -->
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="邮件供应商说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>供应商编码（code）唯一，邮件规则通过编码引用；创建后编码不可变更。</li>
          <li>密码为敏感信息：修改时留空表示保持不变。</li>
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
      <Form.Item label="配置名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 默认邮件服务" />
      </Form.Item>
      <Form.Item label="供应商编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="唯一编码，如 default">
          <template v-if="isEdit" #extra>编码唯一且不可修改</template>
        </Input>
      </Form.Item>
      <Form.Item label="发送方式" name="bean">
        <Select
          v-model:value="editForm.bean"
          :disabled="isEdit"
          placeholder="请选择发送方式"
          :options="beanOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
        <template v-if="isEdit" #extra>发送方式不可修改</template>
      </Form.Item>
      <Form.Item v-if="isDefaultBean" label="SMTP 主机" name="host">
        <Input v-model:value="editForm.host" placeholder="如 smtp.example.com" />
      </Form.Item>
      <Form.Item label="端口" name="port">
        <InputNumber v-model:value="editForm.port" :min="0" class="w-full" placeholder="默认 25" />
      </Form.Item>
      <Form.Item label="用户名" name="username">
        <Input v-model:value="editForm.username" placeholder="如 noreply@example.com" />
      </Form.Item>
      <Form.Item label="密码" name="password">
        <Input
          v-model:value="editForm.password"
          placeholder="新增时必填；修改时留空表示保持不变"
          type="password"
        />
      </Form.Item>
      <Form.Item label="发件人显示名" name="displayName">
        <Input v-model:value="editForm.displayName" placeholder="如 系统通知 <noreply@example.com>" />
      </Form.Item>
      <Form.Item label="额外属性">
        <div class="space-y-2">
          <div
            v-for="(item, index) in editForm.properties"
            :key="index"
            class="flex items-center gap-2"
          >
            <Input v-model:value="item.key" class="flex-1" placeholder="属性名，如 mail.smtp.auth" />
            <Input v-model:value="item.value" class="flex-1" placeholder="属性值，如 true" />
            <Button danger type="link" @click="removeProperty(index)">删除</Button>
          </div>
          <Button @click="addProperty">+ 添加属性</Button>
        </div>
      </Form.Item>
    </Form>
  </Spin>
</template>
