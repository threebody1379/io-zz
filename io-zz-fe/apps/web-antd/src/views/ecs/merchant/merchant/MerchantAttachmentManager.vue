<script setup lang="ts">
import type {
  MerchantAttachmentFileType,
  MerchantAttachmentInput,
  MerchantAttachmentUsageType,
  OssUploadResp,
  WebOption,
} from '#/api';

import { computed } from 'vue';

import {
  Button,
  Image,
  Input,
  InputNumber,
  message,
  Select,
  Tag,
} from 'ant-design-vue';

import BackendUploader from '#/components/uploader/BackendUploader.vue';

/**
 * 商户 / 门店附件管理器（可编辑）
 * @description 维护 merchant_attachment：商户主体页用于证照（refType=MERCHANT），
 * 门店页用于门头图 / 环境图（refType=STORE）；上传即追加一条，
 * 可编辑名称、用途、顺序，移除；refType / refId 由后端按归属设置。
 */
interface Props {
  disabled?: boolean;
  modelValue?: MerchantAttachmentInput[];
  /** 用途下拉（web-options.usageTypes），缺省用内置兜底 */
  usageOptions?: WebOption[];
}

const props = withDefaults(defineProps<Props>(), {
  disabled: false,
  modelValue: () => [],
  usageOptions: () => [],
});

const emit = defineEmits<{
  'update:modelValue': [value: MerchantAttachmentInput[]];
}>();

/** 用途兜底字典（与后端 MerchantAttachment.UsageType 一致） */
const DEFAULT_USAGE_OPTIONS: WebOption[] = [
  { code: 'LOGO', name: 'Logo/门头图' },
  { code: 'ENVIRONMENT', name: '门店环境' },
  { code: 'LICENSE', name: '营业执照' },
  { code: 'PERMIT', name: '经营许可证' },
  { code: 'OTHER', name: '其它' },
];

const usageOptions = computed(() =>
  props.usageOptions.length ? props.usageOptions : DEFAULT_USAGE_OPTIONS,
);

const sortedItems = computed<MerchantAttachmentInput[]>(() =>
  [...(props.modelValue ?? [])].sort(
    (a, b) => (a.priority ?? 0) - (b.priority ?? 0),
  ),
);

function nextPriority() {
  return (
    (props.modelValue ?? []).reduce((m, a) => Math.max(m, a.priority ?? 0), 0) +
    1
  );
}

/** 上传前记录原始文件，上传成功后据此回填名称 / 文件类型 */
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
  const fileType: MerchantAttachmentFileType = (file?.type ?? '').startsWith(
    'video/',
  )
    ? 'VIDEO'
    : 'IMAGE';
  emit('update:modelValue', [
    ...(props.modelValue ?? []),
    {
      name: fileName || '未命名附件',
      usageType: 'OTHER',
      fileType,
      url,
      priority: nextPriority(),
    },
  ]);
}

function updateItem(
  item: MerchantAttachmentInput,
  patch: Partial<MerchantAttachmentInput>,
) {
  emit(
    'update:modelValue',
    (props.modelValue ?? []).map((a) => (a === item ? { ...a, ...patch } : a)),
  );
}

function removeItem(item: MerchantAttachmentInput) {
  emit(
    'update:modelValue',
    (props.modelValue ?? []).filter((a) => a !== item),
  );
}

function usageText(usage?: MerchantAttachmentUsageType) {
  return (
    usageOptions.value.find((item) => item.code === usage)?.name ?? usage ?? '-'
  );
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
          <Image
            v-if="item.fileType === 'IMAGE' && item.url"
            :src="item.url"
            class="h-full w-full object-cover"
          />
          <div
            v-else
            class="flex h-full w-full items-center justify-center text-muted-foreground"
          >
            <span class="icon-[lucide--film] text-lg"></span>
          </div>
        </div>
        <Input
          :value="item.name ?? ''"
          :disabled="disabled"
          class="max-w-44 flex-1"
          placeholder="附件名称"
          @update:value="(v: string) => updateItem(item, { name: v })"
        />
        <Select
          :value="item.usageType ?? 'OTHER'"
          :disabled="disabled"
          class="w-32"
          :options="
            usageOptions.map((option) => ({
              label: option.name,
              value: option.code,
            }))
          "
          @update:value="
            (v: any) =>
              updateItem(item, { usageType: v as MerchantAttachmentUsageType })
          "
        />
        <Tag :color="item.fileType === 'VIDEO' ? 'blue' : 'green'">
          {{ item.fileType === 'VIDEO' ? '视频' : '图片' }}
        </Tag>
        <div class="flex items-center gap-1 text-xs text-muted-foreground">
          <span>顺序</span>
          <InputNumber
            :value="item.priority ?? 0"
            :disabled="disabled"
            :min="0"
            class="w-16"
            size="small"
            @update:value="
              (v: any) =>
                updateItem(item, { priority: v == null ? 0 : Number(v) })
            "
          />
        </div>
        <Button
          danger
          :disabled="disabled"
          size="small"
          type="link"
          @click="removeItem(item)"
        >
          移除
        </Button>
        <span class="hidden">{{ usageText(item.usageType) }}</span>
      </div>
    </div>
    <div v-else class="text-sm text-muted-foreground">暂无附件</div>

    <BackendUploader
      allow-no-bucket
      biz-type="merchant-attachment"
      :disabled="disabled"
      :before-select="captureFile"
      @success="handleUploaded"
    />
  </div>
</template>
