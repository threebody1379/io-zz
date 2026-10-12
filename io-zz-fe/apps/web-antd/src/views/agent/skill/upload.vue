<script setup lang="ts">
import type { UploadProps } from 'ant-design-vue';

import type {
  EnableStatus,
  SkillContextItem,
  SkillDTO,
  SkillUploadParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin, Upload } from 'ant-design-vue';

import {
  getSkillDetailApi,
  normalizeSkillContext,
  upsertSkillApi,
  uploadSkillApi,
} from '#/api';

import SkillContextEditor from './context-editor.vue';

const props = defineProps<{
  /** 更新资源包时传技能 ID，新增不传 */
  id?: number;
}>();

const emit = defineEmits<{
  /** 上传成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

/** 待上传文件（单文件） */
const file = ref<File>();
const fileSizeText = ref('');

const uploadForm = reactive<{
  context: SkillContextItem[];
  description?: string;
  name?: string;
  status?: EnableStatus;
}>({
  name: '',
  description: '',
  status: 'ENABLE',
  context: [],
});

const acceptHint = '.zip / .tar / .tar.gz / .tgz 等压缩包';

/** 文件大小 → 人类可读 */
function formatSize(size?: number) {
  if (!size || size <= 0) {
    return '-';
  }
  const units = ['B', 'KB', 'MB', 'GB'];
  let n = size;
  let i = 0;
  while (n >= 1024 && i < units.length - 1) {
    n /= 1024;
    i += 1;
  }
  return `${n >= 100 || i === 0 ? Math.round(n) : n.toFixed(1)} ${units[i]}`;
}

/** 选择文件：仅登记，不自动上传（返回 false 阻止 antd 默认上传行为） */
const beforeUpload: UploadProps['beforeUpload'] = (f) => {
  file.value = f as File;
  fileSizeText.value = formatSize((f as File).size);
  return false;
};

/** 移除已选文件 */
function removeFile() {
  file.value = undefined;
  fileSizeText.value = '';
}

function resetForm() {
  file.value = undefined;
  fileSizeText.value = '';
  uploadForm.name = '';
  uploadForm.description = '';
  uploadForm.status = 'ENABLE';
  uploadForm.context = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) {
      return;
    }
    // 更新资源包时回填名称/描述/状态/上下文，避免覆盖已有元数据
    loading.value = true;
    try {
      const detail: SkillDTO = await getSkillDetailApi(id as number);
      uploadForm.name = detail.name ?? '';
      uploadForm.description = detail.description ?? '';
      uploadForm.status = detail.status ?? 'ENABLE';
      uploadForm.context = (detail.context ?? []).map((item) => ({ ...item }));
    } catch {
      message.error('技能详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

const canSubmit = computed(() => !!uploadForm.name?.trim() && !!file.value);

/**
 * 提交上传（由抽屉底栏按钮调用）
 * @returns 是否成功
 */
async function submit(): Promise<boolean> {
  if (!canSubmit.value) {
    message.warning('请填写技能名称并选择压缩包');
    return false;
  }
  saving.value = true;
  try {
    const params: SkillUploadParams = {
      name: uploadForm.name!.trim(),
      file: file.value as File,
      ...((uploadForm.description ?? '').trim()
        ? { description: uploadForm.description!.trim() }
        : {}),
      ...(uploadForm.status ? { status: uploadForm.status } : {}),
      ...(isEdit.value && props.id ? { id: props.id } : {}),
    };
    const result = await uploadSkillApi(params);
    // 上传接口（UploadReq）不接收 context，落库后再用 upsert 写入上下文参数
    const skillId = result?.skill?.id ?? props.id;
    if (skillId) {
      await upsertSkillApi({
        id: skillId,
        name: uploadForm.name!.trim(),
        status: (uploadForm.status ?? 'ENABLE') as EnableStatus,
        context: normalizeSkillContext(uploadForm.context),
      });
    }
    message.success(isEdit.value ? '资源包更新成功' : '上传成功');
    emit('success');
    return true;
  } catch {
    return false;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Form
      :label-col="{ span: 6 }"
      :model="uploadForm"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="技能名称" required>
        <Input v-model:value="uploadForm.name" placeholder="如 网页搜索助手" />
      </Form.Item>
      <Form.Item label="技能描述">
        <Input.TextArea
          v-model:value="uploadForm.description"
          :auto-size="{ minRows: 3, maxRows: 6 }"
          placeholder="技能的用途、能力说明"
        />
      </Form.Item>
      <Form.Item label="状态">
        <Select
          v-model:value="uploadForm.status"
          :options="[
            { label: '启用', value: 'ENABLE' },
            { label: '禁用', value: 'DISABLE' },
          ]"
        />
      </Form.Item>
      <Form.Item label="上下文参数">
        <SkillContextEditor v-model="uploadForm.context" />
      </Form.Item>
      <Form.Item label="压缩包" required>
        <Upload
          :before-upload="beforeUpload"
          :max-count="1"
          :file-list="
            file
              ? [
                  {
                    uid: 'skill-pkg',
                    name: file.name,
                    status: 'done',
                  } as any,
                ]
              : []
          "
          drag
          @remove="removeFile"
        >
          <div class="py-3">
            <div class="text-sm">点击或拖拽压缩包到此区域</div>
            <div class="mt-1 text-xs text-muted-foreground">支持 {{ acceptHint }}</div>
          </div>
        </Upload>
        <div v-if="file" class="mt-1 text-xs text-muted-foreground">
          {{ file.name }}（{{ fileSizeText }}）
        </div>
      </Form.Item>
    </Form>
  </Spin>
</template>
