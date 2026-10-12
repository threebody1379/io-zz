<script setup lang="ts">
import type {
  EnableStatus,
  OssProviderDTO,
  OssProviderFeature,
  OssProviderLocalConfig,
  OssProviderOssConfig,
  OssProviderType,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getOssProviderDetailApi,
  getOssProviderFeatureOptions,
  getOssProviderStatusOptions,
  getOssProviderTypeOptions,
  isLocalConfigType,
  isOssConfigType,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的服务商 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

const statusOptions = ref<WebOption[]>([]);
/** 服务商类型下拉选项（用于类型文本展示） */
const typeOptions = ref<WebOption[]>([]);
/** 服务商特性选项（用于默认服务商标记文本） */
const featureOptions = ref<WebOption[]>([]);
const detailData = ref<null | OssProviderDTO>(null);
const loading = ref(false);

/** 当前服务商类型是否使用 OssConfig（MIN_IO / ALI_OSS） */
const useOssConfig = computed(() => isOssConfigType(detailData.value?.type));
/** 当前服务商类型是否使用 LocalConfig（LOCAL 本地文件，含 rootPath） */
const useLocalConfig = computed(() => isLocalConfigType(detailData.value?.type));

/** 服务商配置 - OssConfig（按 type 解析） */
const ossConfig = computed<Partial<OssProviderOssConfig>>(() => {
  if (!detailData.value || !useOssConfig.value) {
    return {};
  }
  return (detailData.value.config ?? {}) as OssProviderOssConfig;
});

/** 服务商配置 - LocalConfig（按 type 解析） */
const localConfig = computed<Partial<OssProviderLocalConfig>>(() => {
  if (!detailData.value || !useLocalConfig.value) {
    return {};
  }
  return (detailData.value.config ?? {}) as OssProviderLocalConfig;
});

/** 下拉选项 → 文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 服务商状态 → 文本 */
function statusText(status?: EnableStatus) {
  return optionText(statusOptions.value, status);
}

/** 服务商类型 → 文本 */
function typeText(type?: OssProviderType) {
  return optionText(typeOptions.value, type);
}

/** 服务商特性 → 文本 */
function featureText(feature?: OssProviderFeature) {
  return optionText(featureOptions.value, feature);
}

/** 是否默认服务商（Feature.DEFAULT） */
function isDefaultProvider(features?: OssProviderFeature[]) {
  return Boolean(features?.includes('DEFAULT'));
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
      detailData.value = await getOssProviderDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('供应商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getOssProviderStatusOptions().then((options) => {
  statusOptions.value = options;
});
getOssProviderTypeOptions().then((options) => {
  typeOptions.value = options;
});
getOssProviderFeatureOptions().then((options) => {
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
            <div class="text-xs text-muted-foreground">服务商类型</div>
            <div class="mt-1 break-all text-sm">{{ typeText(detailData.type) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">访问端点（endpoint）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.endpoint || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">优先级</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? 100 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">默认服务商</div>
            <div class="mt-1">
              <Tag v-if="isDefaultProvider(detailData.features)" color="blue">
                {{ featureText('DEFAULT') }}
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

      <!-- 配置信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">配置信息</span>
        </div>
        <div v-if="useOssConfig" class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">AccessKey</div>
            <div class="mt-1 break-all text-sm">{{ ossConfig.accessKey || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">区域（region）</div>
            <div class="mt-1 break-all text-sm">{{ ossConfig.region || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">AccessSecret</div>
            <div class="mt-1 text-sm">
              <Tag color="warning">••••••••</Tag>
            </div>
          </div>
        </div>
        <div v-else-if="useLocalConfig" class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">根路径（rootPath）</div>
            <div class="mt-1 break-all text-sm">{{ localConfig.rootPath || '-' }}</div>
          </div>
        </div>
        <div v-else class="text-sm text-muted-foreground">请选择服务商类型</div>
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
