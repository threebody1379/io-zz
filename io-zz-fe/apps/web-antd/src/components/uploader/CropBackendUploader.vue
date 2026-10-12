<script setup lang="ts">
import type { OssProviderType, OssUploadResp } from '#/api';

import { computed, onBeforeUnmount, ref, useTemplateRef } from 'vue';

import { VCropper } from '@vben/common-ui';

import { message, Modal } from 'ant-design-vue';

import BackendUploader from '#/components/uploader/BackendUploader.vue';

/** 裁剪输出尺寸：宽固定 256，按比例等比换算高 */
const CROP_OUTPUT_SIZE = 256;

/**
 * 带裁剪的 OSS 上传组件
 * @description 继承 BackendUploader 的选图 / 预览 / 上传 / 结果展示能力，
 * 选择图片后先弹出裁剪框，裁剪结果作为待上传文件（避免后端接收未裁剪原图）。
 * - 选图通过 BackendUploader 的 beforeSelect 钩子拦截：非图片放行原图，图片打开裁剪弹窗；
 * - 裁剪确认后通过 expose 的 setFile 将裁剪结果注入 BackendUploader；
 * - 业务上下文（providerType / bucketAlias / bizType / bizNo / needPreviewUrl / allowNoBucket）
 *   全部透传 BackendUploader。
 */
interface Props {
  /** 服务商类型（透传 BackendUploader） */
  providerType?: OssProviderType;
  /** 桶别名（透传 BackendUploader） */
  bucketAlias?: string;
  /** 业务类型（透传 BackendUploader） */
  bizType?: string;
  /** 业务单号（透传 BackendUploader） */
  bizNo?: string;
  /** 是否需要预览 URL（透传 BackendUploader） */
  needPreviewUrl?: boolean;
  /** 是否禁用（透传 BackendUploader） */
  disabled?: boolean;
  /** 是否允许未指定上传桶（透传 BackendUploader） */
  allowNoBucket?: boolean;
  /** 必填：图片裁剪比例（如 "1:1" / "16:9"） */
  cropAspectRatio: string;
}

const props = withDefaults(defineProps<Props>(), {
  needPreviewUrl: true,
  disabled: false,
  allowNoBucket: false,
});

const emit = defineEmits<{
  /** 上传成功：透传 BackendUploader 的 success 事件 */
  success: [resp: OssUploadResp];
}>();

const backendRef = useTemplateRef<InstanceType<typeof BackendUploader>>('backendRef');

/** 选图拦截：非图片直接放行（让 BackendUploader 登记原图）；图片打开裁剪弹窗 */
async function handleBeforeSelect(file: File) {
  if (!file.type.startsWith('image/')) {
    return true;
  }
  openCropper(file);
  return false;
}

/** 裁剪弹窗状态 */
const cropperOpen = ref(false);
const cropping = ref(false);
const cropperRef = ref<InstanceType<typeof VCropper>>();
/** 待裁剪图片的本地地址（Blob URL，弹窗关闭后回收） */
const cropSource = ref<string>();

/** 回收待裁剪图片的 Blob URL */
function revokeCropSource() {
  const url = cropSource.value;
  if (url) {
    URL.revokeObjectURL(url);
    cropSource.value = undefined;
  }
}

/** 打开裁剪弹窗 */
function openCropper(file: File) {
  revokeCropSource();
  cropSource.value = URL.createObjectURL(file);
  cropperOpen.value = true;
}

/** 裁剪输出尺寸：按裁剪比例等比换算，避免非方形被拉伸变形 */
const cropOutputSize = computed(() => {
  const match = /^([1-9]\d*):([1-9]\d*)$/.exec(props.cropAspectRatio);
  if (!match?.[1] || !match[2]) {
    return undefined;
  }
  const ratio = Number(match[1]) / Number(match[2]);
  return { height: Math.round(CROP_OUTPUT_SIZE / ratio), width: CROP_OUTPUT_SIZE };
});

/** 裁剪确认：导出裁剪结果并通过 expose 的 setFile 注入到 BackendUploader */
async function handleCropConfirm() {
  cropping.value = true;
  try {
    const output = cropOutputSize.value;
    const result = await cropperRef.value?.getCropImage(
      'image/png',
      0.92,
      'blob',
      output?.width,
      output?.height,
    );
    if (!result || typeof result === 'string') {
      message.warning('裁剪失败，请重新裁剪');
      return;
    }
    const cropped = new File(
      [result as Blob],
      `cropped-${Date.now()}.png`,
      { type: 'image/png' },
    );
    backendRef.value?.setFile(cropped);
    cropperOpen.value = false;
  } finally {
    cropping.value = false;
  }
}

function handleBackendSuccess(resp: OssUploadResp) {
  emit('success', resp);
}

onBeforeUnmount(revokeCropSource);
</script>

<template>
  <BackendUploader
    ref="backendRef"
    :allow-no-bucket="props.allowNoBucket"
    :before-select="handleBeforeSelect"
    :bucket-alias="props.bucketAlias"
    :biz-no="props.bizNo"
    :biz-type="props.bizType"
    :disabled="props.disabled"
    :need-preview-url="props.needPreviewUrl"
    :provider-type="props.providerType"
    @success="handleBackendSuccess"
  />

  <Modal
    v-model:open="cropperOpen"
    :after-close="revokeCropSource"
    :confirm-loading="cropping"
    cancel-text="取消"
    centered
    destroy-on-close
    ok-text="裁剪"
    title="图片裁剪"
    width="560px"
    @ok="handleCropConfirm"
  >
    <div class="flex justify-center py-2">
      <VCropper
        v-if="cropSource"
        ref="cropperRef"
        :aspect-ratio="props.cropAspectRatio"
        :height="320"
        :img="cropSource"
        :width="480"
      />
    </div>
  </Modal>
</template>
