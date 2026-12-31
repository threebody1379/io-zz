<script setup lang="ts">
import type { GoodsAttrDTO, GoodsAttrType, GoodsAttrScope } from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getGoodsAttrDetailApi, getGoodsAttrScopeOptions, getGoodsAttrTypeOptions } from '#/api';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | GoodsAttrDTO>(null);

/** 录入方式字典 */
const typeOptions = ref<{ code: string; name: string }[]>([]);
/** 适用范围字典 */
const scopeOptions = ref<{ code: string; name: string }[]>([]);

/** 录入方式 → 文本 */
function typeText(type?: GoodsAttrType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

/** 适用范围 → 文本 */
function scopeName(code: GoodsAttrScope) {
  return scopeOptions.value.find((item) => item.code === code)?.name ?? code;
}

/** 状态 → 标签色 */
function statusColor(status?: GoodsAttrDTO['status']) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

/** 状态 → 文本 */
function statusText(status?: GoodsAttrDTO['status']) {
  if (status === 'ENABLE') {
    return '启用';
  }
  if (status === 'DISABLE') {
    return '禁用';
  }
  return '-';
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      detailData.value = await getGoodsAttrDetailApi(id as number);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getGoodsAttrTypeOptions().then((options) => {
  typeOptions.value = options;
});
getGoodsAttrScopeOptions().then((options) => {
  scopeOptions.value = options;
});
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
            <div class="text-xs text-muted-foreground">属性名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">属性编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">录入方式</div>
            <div class="mt-1 break-all text-sm">{{ typeText(detailData.type) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">适用范围</div>
            <div class="mt-1 flex flex-wrap gap-1">
              <template v-if="detailData.scopes?.length">
                <Tag v-for="s in detailData.scopes" :key="s">{{ scopeName(s) }}</Tag>
              </template>
              <span v-else>-</span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 break-all text-sm">{{ detailData.priority ?? 0 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div v-if="detailData.type && detailData.type !== 'INPUT'" class="col-span-2">
            <div class="text-xs text-muted-foreground">选项</div>
            <div class="mt-1 flex flex-wrap gap-1">
              <template v-if="detailData.options?.length">
                <Tag v-for="(opt, idx) in detailData.options" :key="idx" class="font-normal">
                  {{ opt.name || opt.code || '-' }}
                  <span v-if="opt.name && opt.code" class="ml-1 text-muted-foreground">
                    ({{ opt.code }})
                  </span>
                </Tag>
              </template>
              <span v-else>-</span>
            </div>
          </div>
        </div>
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
            <div class="mt-1 break-all text-sm">
              {{ detailData.creator || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.modifier || '-' }}
            </div>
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
