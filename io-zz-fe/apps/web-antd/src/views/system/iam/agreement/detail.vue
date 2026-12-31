<script setup lang="ts">
import type {
  AgreementDTO,
  AgreementScene,
  AppDTO,
  EnableStatus,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getAgreementDetailApi,
  getAgreementFeatureOptions,
  getAgreementSceneOptions,
  getAgreementStatusOptions,
  getAppListApi,
} from '#/api';
import RichTextViewer from '#/components/rich-text/RichTextViewer.vue';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<AgreementDTO | null>(null);
const loading = ref(false);
const sceneOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const appNameMap = ref<Map<number, string>>(new Map());

/** 场景 → 文本（未指定场景为全场景通用） */
function sceneText(scene?: AgreementScene | null) {
  if (!scene) return '全场景通用';
  return sceneOptions.value.find((item) => item.code === scene)?.name ?? scene;
}

function featureText(code: string) {
  return featureOptions.value.find((item) => item.code === code)?.name ?? code;
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function appText(appId: number) {
  return appNameMap.value.get(appId) ?? `#${appId}`;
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
      const [detail, apps] = await Promise.all([
        getAgreementDetailApi(id),
        getAppListApi({}).catch(() => [] as AppDTO[]),
      ]);
      detailData.value = detail;
      appNameMap.value = new Map(apps.map((app) => [app.id, app.name]));
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 字典与候选并发加载，失败不阻塞主流程 */
Promise.all([
  getAgreementSceneOptions()
    .then((options) => {
      sceneOptions.value = options;
    })
    .catch(() => {}),
  getAgreementFeatureOptions()
    .then((options) => {
      featureOptions.value = options;
    })
    .catch(() => {}),
  getAgreementStatusOptions()
    .then((options) => {
      statusOptions.value = options;
    })
    .catch(() => {}),
]);
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">业务信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">协议编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">协议名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">协议版本</div>
          <div class="mt-1 break-all text-sm">{{ detailData.version || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">适用场景</div>
          <div class="mt-1 break-all text-sm">{{ sceneText(detailData.scene) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">协议特性</div>
          <div class="mt-1 flex flex-wrap items-center gap-1">
            <Tag
              v-for="item in detailData.features ?? []"
              :key="item"
              color="processing"
            >
              {{ featureText(item) }}
            </Tag>
            <span v-if="!detailData.features?.length" class="text-sm">-</span>
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">适用应用</div>
          <div class="mt-1 flex flex-wrap items-center gap-1">
            <Tag v-for="appId in detailData.appIds ?? []" :key="appId">
              {{ appText(appId) }}
            </Tag>
            <span v-if="!detailData.appIds?.length" class="text-sm">全部应用</span>
          </div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">协议正文</span>
      </div>
      <RichTextViewer :content="detailData.content" empty-text="暂无协议内容" />
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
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
  </Spin>
</template>
