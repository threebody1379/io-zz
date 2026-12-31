<script setup lang="ts">
import type { ImageUploadOptions } from '@vben/plugins/tiptap';

import { computed } from 'vue';

import { VbenTiptap } from '@vben/plugins/tiptap';

import { uploadOssFileApi } from '#/api';

/**
 * 通用富文本编辑器
 * @description 基于 @vben/plugins/tiptap 的统一富文本录入组件，供各业务表单复用：
 * - v-model 绑定的值即后端存储的 HTML 字符串；
 * - 工具栏插图走项目统一的上传接口（/infra/oss/file/upload），上传后插入图片访问地址；
 * - 清空内容统一归一为空串（编辑器清空后残留的 `<p></p>` 不落库），便于后端判空与清空；
 * - 上传业务类型通过 bizType 透传，写入文件记录便于后续检索。
 */
interface Props {
  /** HTML 内容 */
  modelValue?: string;
  /** 空内容占位文案 */
  placeholder?: string;
  /** 编辑区最小高度（px） */
  minHeight?: number;
  /** 编辑区最大高度（px），超出滚动 */
  maxHeight?: number;
  /** 只读/禁用 */
  disabled?: boolean;
  /** OSS 业务类型（如 spu-detail） */
  bizType?: string;
  /** 是否显示全屏预览按钮 */
  previewable?: boolean;
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: '',
  placeholder: '请输入内容，可通过工具栏插入图片',
  minHeight: 260,
  maxHeight: 520,
  disabled: false,
  bizType: 'rich-text',
  previewable: true,
});

const emit = defineEmits<{
  'update:modelValue': [value: string];
}>();

/** 空内容判定：无文本且无图片即视为空（编辑器清空后会残留 `<p></p>`） */
function isEmptyHtml(html: string): boolean {
  if (!html) {
    return true;
  }
  if (/<img[\s>]/i.test(html)) {
    return false;
  }
  return html.replace(/<[^>]*>/g, '').replace(/&nbsp;/g, '').trim() === '';
}

/** 双向绑定：空内容统一回传空串 */
const innerValue = computed({
  get: () => props.modelValue ?? '',
  set: (value: string) => {
    emit('update:modelValue', isEmptyHtml(value) ? '' : value);
  },
});

/** 富文本内插图：直接调用统一上传接口，返回访问地址供编辑器插入 img */
const imageUpload = computed<ImageUploadOptions>(() => ({
  accept: 'image/*',
  upload: async (file) => {
    const resp = await uploadOssFileApi({
      file,
      bizType: props.bizType,
      needPreviewUrl: true,
    });
    const url = resp?.previewUrl?.trim() || resp?.url?.trim();
    if (!url) {
      throw new Error('未获取到图片访问地址');
    }
    return url;
  },
}));
</script>

<template>
  <VbenTiptap
    v-model="innerValue"
    :editable="!disabled"
    :image-upload="imageUpload"
    :max-height="maxHeight"
    :min-height="minHeight"
    :placeholder="placeholder"
    :previewable="previewable"
    :toolbar="!disabled"
  />
</template>
