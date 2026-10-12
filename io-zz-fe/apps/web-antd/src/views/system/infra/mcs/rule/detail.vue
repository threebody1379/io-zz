<script setup lang="ts">
import type { EnableStatus, McsRuleDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMcsPushTypeOptions,
  getMcsRuleDetailApi,
  getMcsRuleStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | McsRuleDTO>(null);
const loading = ref(false);

const pushTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

const pushTypeMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of pushTypeOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

const statusMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of statusOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

function pushTypeText(type?: string) {
  if (!type) {
    return '-';
  }
  return pushTypeMap.value[type] ?? type;
}

function statusText(status?: EnableStatus) {
  if (!status) {
    return '-';
  }
  return statusMap.value[status] ?? status;
}

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : 'error';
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
      detailData.value = await getMcsRuleDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('消息规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMcsPushTypeOptions().then((options) => {
  pushTypeOptions.value = options;
});
getMcsRuleStatusOptions().then((options) => {
  statusOptions.value = options;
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
            <div class="text-xs text-muted-foreground">规则名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">规则编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">渠道数</div>
            <div class="mt-1 text-sm">{{ detailData.items?.length ?? 0 }}</div>
          </div>
        </div>
      </section>

      <!-- 消息模板 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">消息模板</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">标题模板</div>
            <div class="mt-1 break-all whitespace-pre-wrap text-sm">
              {{ detailData.title || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">内容模板</div>
            <div class="mt-1 break-all whitespace-pre-wrap text-sm">
              {{ detailData.templateContent || '-' }}
            </div>
          </div>
          <div v-if="detailData.title || detailData.templateContent" class="col-span-2">
            <div class="text-xs text-muted-foreground">占位符说明</div>
            <div class="mt-1 text-sm text-text-tertiary">
              支持 ${param} 占位，发送消息时以模板参数渲染标题与内容。
            </div>
          </div>
        </div>
      </section>

      <!-- 渠道配置 -->
      <template v-if="(detailData.items ?? []).length">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">渠道配置</span>
          </div>
          <div class="flex flex-col gap-3">
            <div
              v-for="(item, index) in detailData.items ?? []"
              :key="index"
              class="flex items-center gap-3 rounded-md border border-border px-3 py-2"
            >
              <Tag :color="item.status === 'ENABLE' ? 'processing' : 'default'">
                {{ pushTypeText(item.pushType) }}
              </Tag>
              <span class="min-w-0 flex-1 break-all text-sm">
                <span class="text-muted-foreground">渠道规则码：</span>
                <span>{{ item.ruleCode || '站内信无需配置' }}</span>
              </span>
              <Tag :color="statusColor(item.status)">
                {{ statusText(item.status) }}
              </Tag>
            </div>
          </div>
        </section>
      </template>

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
