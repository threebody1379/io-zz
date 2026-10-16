<script setup lang="ts">
import type { FormDTO, FormDesign, FormStatus } from '#/api';

import { computed, ref, watch } from 'vue';

import { Alert, Spin, Tag } from 'ant-design-vue';

import { getFormDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | FormDTO>(null);

/** 表单设计器产物（用于预览渲染） */
const rule = ref<Record<string, unknown>[]>([]);
const option = ref<Record<string, unknown>>({});

/** 预览态：整体禁用，作为只读展示 */
const previewOption = computed(() => ({ ...option.value, disabled: true }));

/** 表单预览数据（v-model） */
const formData = ref<Record<string, unknown>>({});

/** 状态 → 标签色 */
function statusColor(status?: FormStatus) {
  if (status === 'ENABLED') {
    return 'success';
  }
  if (status === 'DISABLED') {
    return 'error';
  }
  return 'default';
}

function statusText(status?: FormStatus) {
  if (status === 'ENABLED') {
    return '启用';
  }
  if (status === 'DISABLED') {
    return '停用';
  }
  return '草稿';
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    rule.value = [];
    option.value = {};
    formData.value = {};
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      const detail = await getFormDetailApi(id as number);
      detailData.value = detail;
      const design = detail.ext?.design as FormDesign | undefined;
      rule.value = (design?.rule as Record<string, unknown>[]) ?? [];
      option.value = design?.option ?? {};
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
      <!-- 业务信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">表单编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">表单名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">版本号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.version ?? '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">说明</div>
            <div class="mt-1 break-all text-sm">{{ detailData.description || '-' }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 表单预览 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">表单预览</span>
        </div>
        <Alert
          v-if="rule.length === 0"
          class="mb-3"
          message="该表单暂无设计内容"
          show-icon
          type="warning"
        />
        <form-create
          v-else
          v-model="formData"
          :option="previewOption"
          :rule="rule"
        />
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
