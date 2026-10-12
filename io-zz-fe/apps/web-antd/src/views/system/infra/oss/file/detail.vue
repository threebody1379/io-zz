<script setup lang="ts">
import type {
  OssFileDTO,
  OssFileType,
  OssProviderBucketDTO,
  OssProviderDTO,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getOssBucketPageApi,
  getOssFileDetailApi,
  getOssFileTypeOptions,
  getOssProviderListApi,
  getOssProviderTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的文件 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

/** 文件分类下拉选项 */
const fileTypeOptions = ref<WebOption[]>([]);
/** 服务商/桶列表（用于把 ID 解析为名称） */
const providers = ref<OssProviderDTO[]>([]);
/** 服务商类型下拉选项（用于把 type 渲染为展示文本） */
const providerTypeOptions = ref<WebOption[]>([]);

/** 服务商 ID → 展示文本（provider 无 name 字段，按 type 的 desc 展示） */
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
const buckets = ref<OssProviderBucketDTO[]>([]);
const detailData = ref<null | OssFileDTO>(null);
const loading = ref(false);

/** 文件分类 → 文本 */
function fileTypeText(fileType?: OssFileType) {
  return (
    fileTypeOptions.value.find((item) => item.code === fileType)?.name ??
    fileType ??
    '-'
  );
}

/** 服务商 ID → 名称 */
function providerName(providerId?: number) {
  return providerLabel(providerId);
}

/** 桶 ID → 别名 */
function bucketAlias(bucketId?: number) {
  return (
    buckets.value.find((item) => item.id === bucketId)?.alias ??
    (bucketId ? `桶 #${bucketId}` : '-')
  );
}

/** 文件大小（字节） → 人类可读 */
function fileSizeText(size = 0) {
  if (size <= 0) {
    return '-';
  }
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let index = 0;
  let result = size;
  while (result >= 1024 && index < units.length - 1) {
    result /= 1024;
    index += 1;
  }
  return `${result >= 100 || index === 0 ? Math.round(result) : result.toFixed(2)} ${units[index]}`;
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getOssFileDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('文件详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getOssFileTypeOptions().then((options) => {
  fileTypeOptions.value = options;
});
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
    buckets.value = pageData.records ?? [];
  })
  .catch(() => {
    buckets.value = [];
  });
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 文件信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">文件信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">文件名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">文件分类</div>
            <div class="mt-1">
              <Tag>{{ fileTypeText(detailData.fileType) }}</Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">对象 key（fileKey）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.fileKey || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">后缀</div>
            <div class="mt-1 text-sm">{{ detailData.suffix || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">MIME 类型</div>
            <div class="mt-1 break-all text-sm">{{ detailData.mime || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">文件大小</div>
            <div class="mt-1 text-sm">{{ fileSizeText(detailData.size) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">文件 MD5</div>
            <div class="mt-1 break-all text-sm">{{ detailData.md5 || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">访问 URL</div>
            <div class="mt-1 break-all text-sm">
              <a v-if="detailData.url" :href="detailData.url" target="_blank">
                {{ detailData.url }}
              </a>
              <span v-else>-</span>
            </div>
          </div>
        </div>
      </section>

      <!-- 归属信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">归属信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">所属服务商</div>
            <div class="mt-1 break-all text-sm">{{ providerName(detailData.providerId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属桶</div>
            <div class="mt-1 break-all text-sm">{{ bucketAlias(detailData.bucketId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务类型</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizType || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizNo || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 上传信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">上传信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">上传时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.uploadTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
