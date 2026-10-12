<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  McpServerDTO,
  McpServerType,
  McpServerUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getMcpServerDetailApi, getMcpServerTypeOptions, upsertMcpServerApi } from '#/api';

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
  args?: string;
  command?: string;
  name?: string;
  remark?: string;
  shortDesc?: string;
  status?: EnableStatus;
  type?: McpServerType;
  url?: string;
}>({
  name: '',
  type: undefined,
  url: '',
  command: '',
  args: '',
  shortDesc: '',
  remark: '',
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入服务器名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择连接类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const typeOptions = ref<WebOption[]>([]);

/** 连接类型是否为远程方式（SSE / STREAMABLE_HTTP）：展示 url */
const isRemoteType = computed(() => editForm.type === 'SSE' || editForm.type === 'STREAMABLE_HTTP');

/** 连接类型是否为本地方式（STDIO）：展示 command + args */
const isStdioType = computed(() => editForm.type === 'STDIO');

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.type = undefined;
  editForm.url = '';
  editForm.command = '';
  editForm.args = '';
  editForm.shortDesc = '';
  editForm.remark = '';
  editForm.status = 'ENABLE';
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
      const detail: McpServerDTO = await getMcpServerDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.type = detail.type;
      editForm.url = detail.url ?? '';
      editForm.command = detail.command ?? '';
      editForm.args = detail.args ?? '';
      editForm.shortDesc = detail.shortDesc ?? '';
      editForm.remark = detail.remark ?? '';
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('MCP Server 详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMcpServerTypeOptions().then((options) => {
  typeOptions.value = options;
});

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
  saving.value = true;
  try {
    const params: McpServerUpsertParams = {
      name: trimText(editForm.name) ?? '',
      type: editForm.type as McpServerType,
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      ...(isRemoteType.value && trimText(editForm.url)
        ? { url: trimText(editForm.url) }
        : {}),
      ...(isStdioType.value && trimText(editForm.command)
        ? { command: trimText(editForm.command) }
        : {}),
      ...(isStdioType.value && trimText(editForm.args)
        ? { args: trimText(editForm.args) }
        : {}),
      ...(trimText(editForm.shortDesc) ? { shortDesc: trimText(editForm.shortDesc) } : {}),
      ...(trimText(editForm.remark) ? { remark: trimText(editForm.remark) } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertMcpServerApi(params);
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
      <Form.Item label="服务器名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 我的 RAG MCP" />
      </Form.Item>
      <Form.Item label="连接类型" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择连接类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <template v-if="isRemoteType">
        <Form.Item label="远程地址" name="url">
          <Input v-model:value="editForm.url" placeholder="https://...（SSE / HTTP 使用）" />
        </Form.Item>
      </template>
      <template v-if="isStdioType">
        <Form.Item label="启动命令" name="command">
          <Input v-model:value="editForm.command" placeholder="如 npx" />
        </Form.Item>
        <Form.Item label="运行参数" name="args">
          <Input
            v-model:value="editForm.args"
            placeholder='JSON 数组，如 ["-y","@modelcontextprotocol/server-everything"]'
          />
        </Form.Item>
      </template>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="[
            { label: '启用', value: 'ENABLE' },
            { label: '禁用', value: 'DISABLE' },
          ]"
        />
      </Form.Item>
      <Form.Item label="简短描述" name="shortDesc">
        <Input v-model:value="editForm.shortDesc" placeholder="可空" />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input.TextArea v-model:value="editForm.remark" placeholder="备注信息（可选）" :rows="3" />
      </Form.Item>
    </Form>
  </Spin>
</template>
