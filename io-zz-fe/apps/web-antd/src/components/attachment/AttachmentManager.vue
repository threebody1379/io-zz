<script setup lang="ts">
import type { GoodsAttachmentFileType, GoodsAttachmentInput, OssUploadResp } from '#/api';

import { computed } from 'vue';

import BackendUploader from '#/components/uploader/BackendUploader.vue';

import { Button, Image, Input, InputNumber, message, Tag } from 'ant-design-vue';

/**
 * 附件管理器（可编辑）
 * @description 在 SPU/SKU/Category 表单中维护其附件（goods_attachment，直接归属该对象）：
 * 上传文件即追加一条附件（name/fileType/url/priority），可编辑名称、调整顺序、移除；
 * 仅回传 name/fileType/url/priority，refType/refId 由后端按所属对象设置。
 */
interface Props {
  modelValue?: GoodsAttachmentInput[];
  disabled?: boolean;
}

const props = withDefaults(defineProps<Props>(), {
  disabled: false,
});

const emit = defineEmits<{
  'update:modelValue': [value: GoodsAttachmentInput[]];
}>();

const sortedItems = computed<GoodsAttachmentInput[]>(() =>
  [...(props.modelValue ?? [])].sort(
    (a, b) => (a.priority ?? 0) - (b.priority ?? 0),
  ),
);

function nextPriority() {
  return (props.modelValue ?? []).reduce((m, a) => Math.max(m, a.priority ?? 0), 0) + 1;
}

/** 上传前记录原始文件，上传成功后据此回填名称/文件类型 */
let pendingFile: File | undefined;

function captureFile(file: File) {
  pendingFile = file;
  return true;
}

function handleUploaded(resp: OssUploadResp) {
  const file = pendingFile;
  const url = resp.previewUrl || resp.url;
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  const fileName = file?.name ?? '';
  const fileType: GoodsAttachmentFileType = (file?.type ?? '').startsWith('video/')
    ? 'VIDEO'
    : 'IMAGE';
  emit('update:modelValue', [
    ...(props.modelValue ?? []),
    { name: fileName || '未命名附件', fileType, url, priority: nextPriority() },
  ]);
}

function updateItem(item: GoodsAttachmentInput, patch: Partial<GoodsAttachmentInput>) {
  emit(
    'update:modelValue',
    (props.modelValue ?? []).map((a) => (a === item ? { ...a, ...patch } : a)),
  );
}

function removeItem(item: GoodsAttachmentInput) {
  emit('update:modelValue', (props.modelValue ?? []).filter((a) => a !== item));
}
</script>

<template>
  <div class="space-y-3">
    <div v-if="sortedItems.length" class="space-y-2">
      <div
        v-for="item in sortedItems"
        :key="item.url"
        class="flex items-center gap-3 rounded border border-border px-3 py-2"
      >
        <div class="h-12 w-12 shrink-0 overflow-hidden rounded bg-muted/30">
          <!-- 图片可点击放大查看（预览层），便于在编辑态核对附件内容 -->
          <Image
            v-if="item.fileType === 'IMAGE' && item.url"
            :src="item.url"
            class="h-full w-full object-cover"
          />
          <div
            v-else
            class="flex h-full w-full items-center justify-center text-muted-foreground"
          >
            <span class="icon-[lucide--film] text-lg" />
          </div>
        </div>
        <Input
          :value="item.name ?? ''"
          :disabled="disabled"
          class="max-w-56 flex-1"
          placeholder="附件名称"
          @update:value="(v: string) => updateItem(item, { name: v })"
        />
        <Tag :color="item.fileType === 'VIDEO' ? 'blue' : 'green'">
          {{ item.fileType === 'VIDEO' ? '视频' : '图片' }}
        </Tag>
        <div class="flex items-center gap-1 text-xs text-muted-foreground">
          <span>顺序</span>
          <InputNumber
            :value="item.priority ?? 0"
            :disabled="disabled"
            size="small"
            class="w-16"
            :min="0"
            @update:value="(v: any) => updateItem(item, { priority: v == null ? 0 : Number(v) })"
          />
        </div>
        <Button size="small" type="link" danger :disabled="disabled" @click="removeItem(item)">
          移除
        </Button>
      </div>
    </div>
    <div v-else class="text-sm text-muted-foreground">暂无附件</div>

    <BackendUploader
      biz-type="attachment"
      allow-no-bucket
      :disabled="disabled"
      :before-select="captureFile"
      @success="handleUploaded"
    />
  </div>
</template>
