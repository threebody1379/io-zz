<script setup lang="ts">
import type { EnableStatus, LogisticsSupplierDTO } from '#/api';

import { computed, ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getLogisticsSupplierDetailApi, getTmsSupplierTypeOptions } from '#/api';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | LogisticsSupplierDTO>(null);
/** 类型编码 → 中文名 */
const typeTextMap = ref<Record<string, string>>({});

/** 状态 → 标签色 */
function statusColor(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return '启用';
  }
  if (status === 'DISABLE') {
    return '禁用';
  }
  return '-';
}

const typeText = computed(() => {
  const type = detailData.value?.type;
  return (type && typeTextMap.value[type]) || type || '-';
});

/** 接入参数展示：转成「标签: 值」列表，省略空值 */
const extEntries = computed(() => {
  const ext = detailData.value?.ext;
  if (!ext || typeof ext !== 'object') {
    return [];
  }
  return Object.entries(ext)
    .filter(([, v]) => v !== undefined && v !== null && v !== '')
    .map(([k, v]) => ({ key: k, value: String(v) }));
});

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      const [options] = await Promise.all([
        getTmsSupplierTypeOptions(),
        id !== undefined && Number.isInteger(id) && id > 0
          ? getLogisticsSupplierDetailApi(id as number).then((detail) => {
              detailData.value = detail;
            })
          : Promise.resolve(),
      ]);
      typeTextMap.value = Object.fromEntries(
        options.map((item) => [item.code, item.name]),
      );
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 基本信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">承运商编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型</div>
            <div class="mt-1 break-all text-sm">{{ typeText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">优先级</div>
            <div class="mt-1 break-all text-sm">{{ detailData.priority ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">说明</div>
            <div class="mt-1 break-all text-sm">{{ detailData.description || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">所属组织</div>
            <div class="mt-1 break-all text-sm">{{ detailData.orgName || '-' }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 接入参数 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">接入参数</span>
        </div>
        <div
          v-if="extEntries.length"
          class="grid grid-cols-2 gap-x-6 gap-y-4"
        >
          <div v-for="entry in extEntries" :key="entry.key" class="col-span-2">
            <div class="text-xs text-muted-foreground">{{ entry.key }}</div>
            <div class="mt-1 break-all text-sm">{{ entry.value }}</div>
          </div>
        </div>
        <div v-else class="text-sm text-muted-foreground">无接入参数</div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 系统信息 -->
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
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
