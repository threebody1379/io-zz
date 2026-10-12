<script setup lang="ts">
import type { UploadFile } from 'ant-design-vue';

import type { OssProviderType, OssUploadResp } from '#/api';

import { computed, onBeforeUnmount, ref, watch } from 'vue';

import { Button, message, Modal, Space, Upload } from 'ant-design-vue';

import { uploadOssFileApi } from '#/api';

/**
 * 后端 OSS 文件上传组件（对接 /oss/file/upload）
 * @description 通用文件上传：选择一个或多个文件后点击「开始上传」，文件经 infra-server 落到 OSS
 * 并自动登记文件记录（与后续的“直接上传”区分，本组件走后端统一上传入口）。
 * - 上传目标由使用方以 props 指定：服务商类型（providerType）+ 桶别名（bucketAlias）；
 * - 桶别名未传时回落 .env 的 VITE_DEFAULT_UPLOAD_BUCKET_ALIAS 默认桶；
 * - 允许未指定上传桶（allowNoBucket）时，目标由后端默认策略处理；
 * - 业务上下文（bizType / bizNo）可在 props 声明，随请求写入便于后续检索；
 * - 开启多文件（multiple）后支持多选，每张图片本地预览独立固定大小框；
 * - 选图前可由 beforeSelect 拦截（用于裁剪场景等），返回 false 阻止登记原图；
 * - 上传成功后触发 success 事件并回传后端响应（多文件时按顺序多次触发）。
 */
interface BackendUploaderProps {
  /** 服务商类型（LOCAL / MIN_IO / ALI_OSS）；缺省时由后端按默认服务商处理 */
  providerType?: OssProviderType;
  /** 桶别名（oss bucket 的 alias）；缺省回落默认上传桶别名（.env 配置） */
  bucketAlias?: string;
  /** 业务类型（如 avatar / receipt） */
  bizType?: string;
  /** 业务单号（业务侧标识） */
  bizNo?: string;
  /** 是否需要预览 URL */
  needPreviewUrl?: boolean;
  /** 是否禁用选择/上传（如父级正在关闭弹层） */
  disabled?: boolean;
  /**
   * 是否允许未指定上传桶
   * @default false
   * @description 为 true 时，未指定桶别名/服务商也允许上传，目标由后端默认策略处理
   * （如个人头像等无需感知 OSS 桶的业务场景）
   */
  allowNoBucket?: boolean;
  /**
   * 是否支持多文件
   * @default false
   * @description 为 true 时允许多选，本地预览按固定大小独立框显示；
   * 上传按顺序逐个调用接口，每个文件成功后各 emit 一次 success
   */
  multiple?: boolean;
  /**
   * 选图前拦截钩子
   * @description 在 antd Upload beforeUpload 之前执行；
   * 返回 false 阻止原图登记（可由调用方打开裁剪/校验等流程后通过 setFile 注入新文件）；
   * 返回 true 时按原逻辑登记原文件
   */
  beforeSelect?: (file: File) => boolean | Promise<boolean>;
}

const props = withDefaults(defineProps<BackendUploaderProps>(), {
  needPreviewUrl: true,
  disabled: false,
  allowNoBucket: false,
  multiple: false,
});

const emit = defineEmits<{
  /** 上传成功：回传后端返回（url / fileKey / previewUrl / md5 等），父级可关闭弹层并刷新列表 */
  success: [resp: OssUploadResp];
}>();

/** .env 配置的默认上传桶别名（VITE_DEFAULT_UPLOAD_BUCKET_ALIAS） */
const defaultBucketAlias =
  (import.meta.env.VITE_DEFAULT_UPLOAD_BUCKET_ALIAS ?? '').trim() || undefined;

/** 最终桶别名：显式 bucketAlias 优先，缺省回落默认桶别名 */
const effectiveBucketAlias = computed(
  () => props.bucketAlias?.trim() || defaultBucketAlias,
);

/** 上传目标提示文案 */
const targetText = computed(() => {
  const alias = effectiveBucketAlias.value;
  if (alias) {
    return props.providerType ? `${props.providerType} / ${alias}` : alias;
  }
  if (props.providerType) {
    return props.providerType;
  }
  // 未指定桶/服务商：允许无桶上传时交由后端默认策略处理
  return props.allowNoBucket
    ? '未指定（由后端默认处理）'
    : '未指定（请选择桶或配置默认桶）';
});

/** 当前待上传文件列表（单文件：始终 0 或 1 项；多文件：可多项） */
const fileList = ref<UploadFile[]>([]);
const uploading = ref(false);

/** 已选图片文件的本地预览地址（与 fileList 等长；非图片位置为 undefined） */
const localPreviewUrls = ref<(string | undefined)[]>([]);
/** 是否有本地图片预览（控制本地预览区域显隐） */
const hasLocalImage = computed(() => localPreviewUrls.value.some(Boolean));

/** 上传结果列表（每次成功追加；用于结果区展示） */
const lastResults = ref<OssUploadResp[]>([]);

/** 当前预览弹窗展示的文件结果 */
const previewTarget = ref<OssUploadResp>();

/** 文件大小 → 人类可读 */
function fileSizeText(size?: number) {
  if (!size || size <= 0) {
    return '-';
  }
  const units = ['B', 'KB', 'MB', 'GB'];
  let n = size;
  let index = 0;
  while (n >= 1024 && index < units.length - 1) {
    n /= 1024;
    index += 1;
  }
  return `${n >= 100 || index === 0 ? Math.round(n) : n.toFixed(1)} ${units[index]}`;
}

/** 按下标回收本地预览 Blob URL */
function revokeLocalPreviewAt(index: number) {
  const url = localPreviewUrls.value[index];
  if (url) {
    URL.revokeObjectURL(url);
    localPreviewUrls.value[index] = undefined;
  }
}

/** 全部回收本地预览 Blob URL */
function revokeAllLocalPreviews() {
  localPreviewUrls.value.forEach((_, i) => revokeLocalPreviewAt(i));
}

/**
 * 追加一个待上传文件
 * @description 单文件模式：清空已有项后登记；多文件模式：追加
 */
function addFile(file: File) {
  // 单文件模式：先清空旧的预览与文件
  if (!props.multiple) {
    revokeAllLocalPreviews();
    fileList.value = [];
  }
  fileList.value.push({
    uid: `${Date.now()}-${file.name}-${fileList.value.length}`,
    name: file.name,
    size: file.size,
    status: 'done',
    originFileObj: file,
  } as UploadFile);
  localPreviewUrls.value.push(
    file.type.startsWith('image/') ? URL.createObjectURL(file) : undefined,
  );
}

/** 移除指定下标的待上传文件 */
function removeFileAt(index: number) {
  revokeLocalPreviewAt(index);
  fileList.value.splice(index, 1);
  localPreviewUrls.value.splice(index, 1);
}

/** 清空所有待上传文件与本地预览（不清理上传结果） */
function clearFiles() {
  revokeAllLocalPreviews();
  fileList.value = [];
  localPreviewUrls.value = [];
}

/** 选图拦截（beforeSelect）后，外部将裁剪等处理结果以 setFile 注入 */
function setFile(file: File) {
  addFile(file);
}

/** 暴露给父组件的 API（裁剪场景注入文件 / 主动清理） */
defineExpose({ setFile, clearFiles, removeFile: removeFileAt });

/** 选择文件：先经 beforeSelect 拦截，未拦截则直接登记 */
async function handleBeforeUpload(file: File) {
  if (props.beforeSelect) {
    let pass = true;
    try {
      pass = await props.beforeSelect(file);
    } catch {
      pass = false;
    }
    if (!pass) {
      return false;
    }
  }
  addFile(file);
  return false;
}

/** 预览弹窗显隐与目标 */
const previewModalOpen = ref(false);
function openPreview(item: OssUploadResp) {
  previewTarget.value = item;
  previewModalOpen.value = true;
}
const previewSource = computed(
  () => previewTarget.value?.previewUrl || previewTarget.value?.url,
);
const isPreviewImage = computed(() => {
  const source = previewSource.value;
  if (!source) {
    return false;
  }
  return /\.(png|jpe?g|gif|webp|svg|bmp|avif|ico)$/i.test(
    source.split(/[?#]/)[0] ?? '',
  );
});

/** 开始上传：单文件 1 次调用；多文件按顺序循环调用，每个成功 emit 一次 */
async function handleUpload() {
  if (uploading.value || props.disabled) {
    return;
  }
  const items: File[] = [];
  for (const f of fileList.value) {
    if (f.originFileObj) {
      items.push(f.originFileObj as File);
    }
  }
  if (!items.length) {
    message.warning('请先选择要上传的文件');
    return;
  }
  const bucketAlias = effectiveBucketAlias.value;
  if (!bucketAlias && !props.providerType && !props.allowNoBucket) {
    message.warning('未指定上传桶，请选择桶或在 .env 中配置默认桶别名');
    return;
  }
  uploading.value = true;
  const successCount = { value: 0 };
  try {
    for (const file of items) {
      const resp = await uploadOssFileApi({
        file,
        needPreviewUrl: props.needPreviewUrl,
        ...(bucketAlias ? { bucketAlias } : {}),
        ...(props.providerType ? { providerType: props.providerType } : {}),
        ...(props.bizType?.trim() ? { bizType: props.bizType.trim() } : {}),
        ...(props.bizNo?.trim() ? { bizNo: props.bizNo.trim() } : {}),
      });
      lastResults.value.push(resp);
      successCount.value += 1;
      emit('success', resp);
    }
    message.success(
      items.length === 1
        ? '上传成功'
        : `已上传 ${successCount.value}/${items.length} 个文件`,
    );
    // 上传完成后清空待传列表与本地预览（保留结果供查看）
    clearFiles();
  } finally {
    uploading.value = false;
  }
}

/** 目标参数变化时清理已选文件与本地结果，避免误导 */
watch(
  () => [
    props.bucketAlias,
    props.providerType,
    props.bizType,
    props.bizNo,
    props.disabled,
  ],
  () => {
    if (props.disabled) {
      return;
    }
    lastResults.value = [];
    previewModalOpen.value = false;
    clearFiles();
  },
);

/** 卸载时回收本地资源，避免 Blob URL 泄漏 */
onBeforeUnmount(revokeAllLocalPreviews);
</script>

<template>
  <div class="space-y-3">
    <!-- 上传目标提示 -->
    <div class="rounded border border-dashed border-border px-3 py-2 text-xs text-muted-foreground">
      上传目标：{{ targetText }}
      <span
        v-if="!props.bucketAlias && defaultBucketAlias"
        class="ml-1"
      >
        （未选桶时使用默认桶）
      </span>
    </div>

    <!-- 文件选择区 -->
    <Upload
      :before-upload="handleBeforeUpload"
      :disabled="uploading || props.disabled"
      :file-list="fileList"
      :max-count="props.multiple ? undefined : 1"
      :multiple="props.multiple"
      :show-upload-list="false"
      drag
    >
      <div class="py-2">
        <template v-if="fileList.length">
          <div class="text-sm font-medium">
            {{
              props.multiple
                ? `已选 ${fileList.length} 个文件`
                : fileList[0]?.name
            }}
          </div>
          <div class="mt-1 text-xs text-muted-foreground">
            <template v-if="props.multiple">
              点击或拖拽可继续添加
            </template>
            <template v-else>
              {{ fileSizeText(fileList[0]?.size) }}，点击可重新选择文件
            </template>
          </div>
        </template>
        <template v-else>
          <div class="text-sm">点击或拖拽文件到此处</div>
          <div class="mt-1 text-xs text-muted-foreground">
            <template v-if="props.multiple">
              支持任意类型文件，可多选上传
            </template>
            <template v-else>
              支持任意类型文件，单文件上传
            </template>
          </div>
        </template>
      </div>
    </Upload>

    <!-- 本地预览：每个图片独立固定大小框；非图片显示文件名/大小 -->
    <div
      v-if="hasLocalImage"
      class="rounded border border-solid border-border px-3 py-2"
    >
      <div class="mb-2 flex items-center justify-between text-xs text-muted-foreground">
        <span>本地预览（尚未上传）</span>
        <Button size="small" type="link" @click="clearFiles">移除</Button>
      </div>
      <div class="grid grid-cols-3 gap-2 sm:grid-cols-4 md:grid-cols-5">
        <div
          v-for="(file, i) in fileList"
          :key="file.uid"
          class="group relative h-28 w-28 overflow-hidden rounded border bg-muted/30"
        >
          <img
            v-if="localPreviewUrls[i]"
            :src="localPreviewUrls[i]"
            class="h-full w-full object-contain"
            alt="本地预览"
          />
          <div
            v-else
            class="flex h-full w-full flex-col items-center justify-center px-1 text-center text-[10px] text-muted-foreground"
          >
            <span class="line-clamp-2 break-all font-medium">{{ file.name }}</span>
            <span class="mt-0.5">{{ fileSizeText(file.size) }}</span>
          </div>
          <button
            class="absolute right-0.5 top-0.5 hidden h-5 w-5 items-center justify-center rounded bg-black/60 text-xs leading-none text-white group-hover:flex"
            type="button"
            @click="removeFileAt(i)"
          >
            ×
          </button>
        </div>
      </div>
    </div>

    <!-- 操作区 -->
    <Space>
      <Button
        :disabled="props.disabled"
        :loading="uploading"
        type="primary"
        @click="handleUpload"
      >
        {{ uploading ? '上传中…' : '开始上传' }}
      </Button>
      <Button
        :disabled="uploading || props.disabled || !fileList.length"
        @click="clearFiles"
      >
        清空
      </Button>
    </Space>

    <!-- 上传结果：单/多条统一以列表展示 -->
    <div
      v-if="lastResults.length"
      class="space-y-2 rounded border border-solid border-border px-3 py-2 text-xs leading-6"
    >
      <div
        v-for="(r, i) in lastResults"
        :key="i"
        class="space-y-1 border-b border-dashed border-border pb-1 last:border-b-0 last:pb-0"
      >
        <div>
          文件 key：
          <span class="break-all font-mono">{{ r.fileKey || '-' }}</span>
        </div>
        <div
          v-if="r.previewUrl || r.url"
          class="flex items-start justify-between gap-3"
        >
          <div class="min-w-0">
            <span class="text-muted-foreground">访问地址：</span>
            <a
              :href="r.previewUrl || r.url"
              class="break-all"
              target="_blank"
            >
              {{ r.previewUrl || r.url }}
            </a>
          </div>
          <Button
            size="small"
            ghost
            type="primary"
            @click="openPreview(r)"
          >
            预览
          </Button>
        </div>
      </div>
    </div>

    <!-- 预览弹窗：图片用 img，其余类型用 iframe 内嵌 -->
    <Modal
      v-model:open="previewModalOpen"
      :footer="null"
      destroy-on-close
      title="文件预览"
      width="760px"
    >
      <div class="flex justify-center py-2">
        <img
          v-if="isPreviewImage"
          :src="previewSource"
          class="max-h-[70vh] max-w-full object-contain"
          alt="文件预览"
        />
        <iframe
          v-else-if="previewSource"
          :src="previewSource"
          class="h-[70vh] w-full rounded"
          title="文件预览"
        />
        <div
          v-else
          class="py-8 text-center text-muted-foreground"
        >
          暂无可用预览地址
        </div>
      </div>
    </Modal>
  </div>
</template>
