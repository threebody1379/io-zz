<script setup lang="ts">
import type { AppDTO, AppLoginType, AppOs, EnableStatus, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Space, Spin, Tag } from 'ant-design-vue';

import {
  getAppDetailApi,
  getAppLoginTypeOptions,
  getAppOsOptions,
  getAppStatusOptions,
  getAppDomainTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的应用 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

/** 登录方式/端平台/状态下拉选项（web-options 缓存，含内置兜底） */
const loginTypeOptions = ref<WebOption[]>([]);
const osOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const appDomainTypeOptions = ref<WebOption[]>([]);
const detailData = ref<AppDTO | null>(null);
const loading = ref(false);

/** 应用状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 端平台 → 文本 */
function osText(os?: AppOs) {
  return osOptions.value.find((item) => item.code === os)?.name ?? os ?? '-';
}

/** 登录方式 → tag 数组（空数组表示不限制） */
function loginTypeTags(types?: AppLoginType[]) {
  if (!types?.length) {
    return [];
  }
  return types.map((type) => ({
    code: type,
    text:
      loginTypeOptions.value.find((item) => item.code === type)?.name ?? type,
  }));
}

/** token 有效期 → 展示文案（空使用全局默认） */
function ttlText(seconds?: number) {
  if (seconds === undefined || seconds === null) {
    return '使用全局默认';
  }
  return `${seconds} 秒`;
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
      // detail 内部已携带 needItems=true，返回各端发布项 items
      detailData.value = await getAppDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('应用详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getAppLoginTypeOptions().then((options) => {
  loginTypeOptions.value = options;
});
getAppOsOptions().then((options) => {
  osOptions.value = options;
});
getAppStatusOptions().then((options) => {
  statusOptions.value = options;
});
getAppDomainTypeOptions().then((options) => {
  appDomainTypeOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 应用信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">应用信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">应用编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">应用名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">领域类型</div>
            <div class="mt-1 break-all text-sm">
              {{ appDomainTypeOptions.find((item) => item.code === detailData?.domainType)?.name ?? detailData.domainType ?? '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">允许登录方式</div>
            <div class="mt-1">
              <template v-if="loginTypeTags(detailData.allowLoginTypes).length">
                <Space :size="4" wrap>
                  <Tag
                    v-for="item in loginTypeTags(detailData.allowLoginTypes)"
                    :key="item.code"
                    color="processing"
                  >
                    {{ item.text }}
                  </Tag>
                </Space>
              </template>
              <span v-else>不限制</span>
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
          <div>
            <div class="text-xs text-muted-foreground">token 有效期</div>
            <div class="mt-1 break-all text-sm">
              access {{ ttlText(detailData.accessTokenTtl) }} /
              refresh {{ ttlText(detailData.refreshTokenTtl) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">应用密钥</div>
            <div class="mt-1 break-all font-mono text-sm">
              {{ detailData.appSecret || '-' }}
            </div>
          </div>
        </div>
      </section>

      <!-- 各端发布项 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">
            各端发布项（{{ detailData.items?.length ?? 0 }}）
          </span>
        </div>
        <template v-if="detailData.items?.length">
          <div class="space-y-2">
            <div
              v-for="item in detailData.items"
              :key="item.id"
              class="flex items-center justify-between gap-3 rounded-md border border-border px-3 py-2"
            >
              <div class="min-w-0">
                <div class="text-sm font-medium">{{ osText(item.os) }}</div>
                <div class="mt-0.5 text-xs text-muted-foreground">
                  最新版本：{{ item.latestVersion || '-' }}
                  <span class="mx-1 opacity-50">·</span>
                  最小可用版本：{{ item.minSupportedVersion || '-' }}
                </div>
              </div>
              <Tag :color="item.status === 'ENABLE' ? 'success' : 'error'" class="shrink-0">
                {{ statusText(item.status) }}
              </Tag>
            </div>
          </div>
        </template>
        <span v-else class="text-sm text-muted-foreground">暂无各端发布项</span>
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
