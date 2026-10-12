<script setup lang="ts">
import type { OssProviderBucketDTO, OssProviderDTO, WebOption } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, Select } from 'ant-design-vue';

import { getOssBucketPageApi, getOssProviderListApi, getOssProviderTypeOptions } from '#/api';

import BackendUploader from '#/components/uploader/BackendUploader.vue';

const emit = defineEmits<{
  /** 取消（由父级关闭抽屉） */
  cancel: [];
  /** 上传成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** .env 配置的默认上传桶别名（未选择桶时的兜底目标） */
const defaultBucketAlias =
  (import.meta.env.VITE_DEFAULT_UPLOAD_BUCKET_ALIAS ?? '').trim() || undefined;

/** 上传表单：供应商 → 联动桶；业务上下文可选用以区分来源 */
const uploadForm = reactive<{
  bizNo?: string;
  bizType?: string;
  bucketId?: number;
  providerId?: number;
}>({
  providerId: undefined,
  bucketId: undefined,
  bizType: undefined,
  bizNo: undefined,
});

/** 供应商/桶下拉数据 */
const providers = ref<OssProviderDTO[]>([]);
const providerTypeOptions = ref<WebOption[]>([]);
/** 全量桶（用于联动过滤与选中桶回显） */
const bucketAll = ref<OssProviderBucketDTO[]>([]);

/** 供应商 ID → 展示文本（provider 无 name 字段，按 type 的 desc 展示） */
function providerLabel(providerId?: number) {
  const provider = providers.value.find((item) => item.id === providerId);
  if (!provider?.type) {
    return providerId ? `#${providerId}` : '-';
  }
  const desc =
    providerTypeOptions.value.find((item) => item.code === provider.type)?.name ??
    provider.type;
  return `${desc}（#${providerId}）`;
}

/** 桶下拉：按当前选中的服务商过滤 */
const bucketOptions = computed(() =>
  bucketAll.value
    .filter(
      (item) =>
        !uploadForm.providerId ||
        uploadForm.bucketId === item.id ||
        item.providerId === uploadForm.providerId,
    )
    .map((item) => ({
      label: item.alias ?? item.name ?? '',
      value: item.id,
    })),
);

/** 选中桶 */
const selectedBucket = computed(() =>
  bucketAll.value.find((item) => item.id === uploadForm.bucketId),
);

/** 目标服务商：优先取选中桶的归属，其次取下拉选中的供应商 */
const targetProvider = computed(() => {
  const pid = selectedBucket.value?.providerId ?? uploadForm.providerId;
  return providers.value.find((item) => item.id === pid);
});

/** 是否展示了默认桶兜底（未选桶且 .env 配置了默认别名） */
const hasDefaultBucket = computed(() => !selectedBucket.value && !!defaultBucketAlias);

/** 切换供应商：已选桶不属于新供应商时清空 */
watch(
  () => uploadForm.providerId,
  (providerId) => {
    const bucket = bucketAll.value.find((item) => item.id === uploadForm.bucketId);
    if (providerId && bucket && bucket.providerId !== providerId) {
      uploadForm.bucketId = undefined;
    }
  },
);

// 供应商/桶/类型字典异步加载（下拉场景，失败降级为空即可）
getOssProviderListApi({ limitSize: 200 })
  .then((list) => {
    providers.value = list ?? [];
  })
  .catch(() => {
    providers.value = [];
  });
getOssProviderTypeOptions().then((options) => {
  providerTypeOptions.value = options;
});
getOssBucketPageApi({ page: 1, pageSize: 200 })
  .then((pageData) => {
    bucketAll.value = pageData.records ?? [];
  })
  .catch(() => {
    bucketAll.value = [];
  });

/** 上传成功：关闭抽屉并刷新列表（具体提示由 BackendUploader 弹出） */
function handleUploadSuccess() {
  emit('success');
}
</script>

<template>
  <div class="space-y-4">
    <!-- 功能说明 -->
    <!-- 功能说明（字号下调，避免说明区抢占表单阅读重心） -->
    <Alert
      class="mb-1 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      show-icon
      type="info"
      message="上传说明"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>先选择所属服务商，桶下拉将联动为该服务商下的桶；两者可选其一。</li>
          <li>
            <template v-if="defaultBucketAlias">
              未选择桶时自动使用默认桶「{{ defaultBucketAlias }}」，无需手动选择。
            </template>
            <template v-else>
              未选择桶且未配置默认桶（.env 的 VITE_DEFAULT_UPLOAD_BUCKET_ALIAS）时将无法上传。
            </template>
          </li>
          <li>上传成功即完成文件登记，可在列表中查看与下载。</li>
        </ul>
      </template>
    </Alert>

    <Form :label-col="{ span: 7 }" :model="uploadForm" :wrapper-col="{ span: 17 }">
      <Form.Item label="所属服务商">
        <Select
          v-model:value="uploadForm.providerId"
          allow-clear
          placeholder="请选择服务商（不选时由系统/默认桶决定）"
          :options="providers.map((item) => ({ label: providerLabel(item.id), value: item.id }))"
        />
      </Form.Item>
      <Form.Item label="所属桶">
        <Select
          v-model:value="uploadForm.bucketId"
          allow-clear
          placeholder="请选择桶（选服务商后联动）"
          :options="bucketOptions"
        />
      </Form.Item>
      <Form.Item label="业务类型">
        <Input
          v-model:value="uploadForm.bizType"
          placeholder="如 avatar / receipt（可选）"
        />
      </Form.Item>
      <Form.Item label="业务单号">
        <Input v-model:value="uploadForm.bizNo" placeholder="业务侧标识（可选）" />
      </Form.Item>
    </Form>

    <div class="my-1 border-t border-dashed border-border"></div>

    <!-- 通用文件上传组件：目标取上方选择的供应商/桶，未选桶时回落默认桶 -->
    <BackendUploader
      :bucket-alias="selectedBucket?.alias ?? undefined"
      :biz-no="uploadForm.bizNo?.trim() || undefined"
      :biz-type="uploadForm.bizType?.trim() || undefined"
      :provider-type="targetProvider?.type"
      @success="handleUploadSuccess"
    />

    <div
      v-if="hasDefaultBucket"
      class="text-xs text-muted-foreground"
    >
      当前未选桶，将上传至默认桶「{{ defaultBucketAlias }}」。
    </div>
  </div>
</template>
