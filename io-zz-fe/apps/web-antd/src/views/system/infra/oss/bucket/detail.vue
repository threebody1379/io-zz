<script setup lang="ts">
import type {
  AlcType,
  EnableStatus,
  OssProviderBucketDTO,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getAlcTypeOptions,
  getOssBucketDetailApi,
  getOssBucketFeatureOptions,
  getOssBucketStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的桶 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
  /** 所属服务商名称（由列表页传入，避免额外请求） */
  providerName?: string;
}>();

const statusOptions = ref<WebOption[]>([]);
/** 访问权限下拉选项 */
const alcTypeOptions = ref<WebOption[]>([]);
/** 特性选项（用于默认桶标记文本） */
const featureOptions = ref<WebOption[]>([]);
const detailData = ref<null | OssProviderBucketDTO>(null);
const loading = ref(false);

/** 下拉选项 → 文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 桶状态 → 文本 */
function statusText(status?: EnableStatus) {
  return optionText(statusOptions.value, status);
}

/** 访问权限 → 文本 */
function alcTypeText(alcType?: AlcType) {
  return optionText(alcTypeOptions.value, alcType);
}

/** 默认桶特性文案 */
function defaultBucketLabel() {
  return featureOptions.value.find((item) => item.code === 'DEFAULT')?.name ?? '默认桶';
}

/**
 * 文件大小上限（字节） → 人类可读
 * @description 后端以字节存储，0/空表示不限制，展示换算为 MB
 */
function fileSizeText(limitFileSize?: number) {
  if (limitFileSize === undefined || limitFileSize === null || limitFileSize <= 0) {
    return '不限';
  }
  return `${(limitFileSize / 1024 / 1024).toFixed(2)} MB`;
}

/** 后缀列表（过滤空值） */
function suffixTags(suffixes?: string[]) {
  return suffixes?.filter((item) => item) ?? [];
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
      detailData.value = await getOssBucketDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('桶详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getOssBucketStatusOptions().then((options) => {
  statusOptions.value = options;
});
getAlcTypeOptions().then((options) => {
  alcTypeOptions.value = options;
});
getOssBucketFeatureOptions().then((options) => {
  featureOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 基础信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基础信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">桶别名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.alias }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">桶名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属服务商</div>
            <div class="mt-1 break-all text-sm">{{ providerName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">访问权限</div>
            <div class="mt-1">
              <Tag :color="detailData.alcType === 'PUBLIC' ? 'blue' : 'default'">
                {{ alcTypeText(detailData.alcType) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">优先级</div>
            <div class="mt-1 text-sm">
              {{ detailData.priority ?? '-' }}
              <span
                v-if="detailData.priority !== undefined && detailData.priority !== null"
                class="text-xs text-muted-foreground"
              >
                （数值越小优先级越高）
              </span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">单文件大小上限</div>
            <div class="mt-1 text-sm">{{ fileSizeText(detailData.limitFileSize) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">默认桶</div>
            <div class="mt-1">
              <Tag v-if="detailData.features?.includes('DEFAULT')" color="blue">
                {{ defaultBucketLabel() }}
              </Tag>
              <span v-else class="text-sm">-</span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
        </div>
      </section>

      <!-- 文件后缀 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">文件后缀</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">允许后缀</div>
            <div class="mt-1 flex flex-wrap gap-1">
              <Tag v-if="suffixTags(detailData.allowSuffix).length === 0" class="mr-0">
                不限制
              </Tag>
              <Tag
                v-for="suffix in suffixTags(detailData.allowSuffix)"
                :key="`allow-${suffix}`"
                class="mr-0"
                color="success"
              >
                .{{ suffix }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">禁止后缀</div>
            <div class="mt-1 flex flex-wrap gap-1">
              <Tag v-if="suffixTags(detailData.forbiddenSuffix).length === 0" class="mr-0">
                无
              </Tag>
              <Tag
                v-for="suffix in suffixTags(detailData.forbiddenSuffix)"
                :key="`forbid-${suffix}`"
                class="mr-0"
                color="error"
              >
                .{{ suffix }}
              </Tag>
            </div>
          </div>
        </div>
      </section>

      <!-- 系统信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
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
