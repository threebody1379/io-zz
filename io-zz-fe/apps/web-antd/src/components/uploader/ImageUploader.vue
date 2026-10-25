<script setup lang="ts">
import type { OssUploadResp } from '#/api';

import { computed, ref } from 'vue';

import { Button, message, Modal, Space } from 'ant-design-vue';

import CropBackendUploader from '#/components/uploader/CropBackendUploader.vue';

/**
 * 通用单图上传组件
 * @description 统一「预览 + 上传 + 移除」的单图录入交互，替代手填 URL 的输入框：
 * - 选择图片后先按 cropAspectRatio 裁剪，再由 CropBackendUploader 上传到 OSS；
 * - 上传成功取 previewUrl / url 回填 v-model（表单值即访问地址）；
 * - 移除时回传空串而非 undefined：后端 updateById 只更新非 null 字段，空串才能真正覆盖旧值；
 * - 业务上下文通过 bizType 透传，写入文件记录便于后续检索。
 */
interface Props {
  /** 图片访问地址（表单值） */
  modelValue?: string;
  /** OSS 业务类型（如 spu-image / brand-logo） */
  bizType?: string;
  /** 裁剪比例，如 1:1 / 16:9 */
  cropAspectRatio?: string;
  /** 是否禁用上传与移除 */
  disabled?: boolean;
  /** 预览框尺寸（px） */
  size?: number;
  /** 上传按钮 / 弹窗标题文案 */
  uploadText?: string;
  /** 无图时占位文案 */
  placeholder?: string;
  /** 预览框右侧说明文案 */
  tip?: string;
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: undefined,
  bizType: 'image',
  cropAspectRatio: '1:1',
  disabled: false,
  size: 56,
  uploadText: '上传图片',
  placeholder: '暂无',
  tip: undefined,
});

const emit = defineEmits<{
  'update:modelValue': [value: string];
}>();

const uploadOpen = ref(false);

const previewUrl = computed(() => props.modelValue?.trim() || undefined);

const boxStyle = computed(() => ({
  height: `${props.size}px`,
  width: `${props.size}px`,
}));

function openUpload() {
  if (props.disabled) {
    return;
  }
  uploadOpen.value = true;
}

/** 上传成功：取后端返回的访问地址回填表单 */
function handleUploaded(resp: OssUploadResp) {
  const url = resp?.previewUrl?.trim() || resp?.url?.trim();
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  emit('update:modelValue', url);
  uploadOpen.value = false;
}

/** 清空图片：回传空串，保证「移除」在保存时能覆盖后端旧值 */
function clearImage() {
  emit('update:modelValue', '');
}
</script>

<template>
  <div class="flex items-center gap-3">
    <button
      type="button"
      class="flex shrink-0 items-center justify-center overflow-hidden rounded border border-border bg-muted/20"
      :style="boxStyle"
      :disabled="disabled"
      @click="openUpload"
    >
      <img
        v-if="previewUrl"
        :src="previewUrl"
        class="h-full w-full object-contain"
        alt="图片"
      />
      <span v-else class="text-xs text-muted-foreground">{{ placeholder }}</span>
    </button>
    <Space>
      <Button size="small" :disabled="disabled" @click="openUpload">
        {{ uploadText }}
      </Button>
      <Button
        v-if="previewUrl"
        danger
        size="small"
        :disabled="disabled"
        @click="clearImage"
      >
        移除
      </Button>
    </Space>
    <span v-if="tip" class="text-xs text-muted-foreground">{{ tip }}</span>

    <Modal
      v-model:open="uploadOpen"
      :footer="null"
      destroy-on-close
      :title="uploadText"
      width="620px"
    >
      <!-- 选择图片后先裁剪，裁剪结果再上传；未指定 OSS 桶时由后端默认处理 -->
      <CropBackendUploader
        allow-no-bucket
        :biz-type="bizType"
        :crop-aspect-ratio="cropAspectRatio"
        @success="handleUploaded"
      />
    </Modal>
  </div>
</template>
