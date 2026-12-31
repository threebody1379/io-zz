<script setup lang="ts">
import type {
  PayChannelConfigField,
  PayChannelConfigFieldMeta,
  PayChannelDTO,
  PayChannelTypeOption,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import {
  getPayChannelDetailApi,
  getPayChannelTypeOptions,
  getPayChannelWebOptions,
  resolvePayChannelConfigFields,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | PayChannelDTO>(null);

/** 字典选项 */
const typeOptions = ref<PayChannelTypeOption[]>([]);
const sceneOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** 按渠道类型展开的参数字段（顺序与后端参数类一致） */
const configFields = computed<
  Array<PayChannelConfigField & { meta: PayChannelConfigFieldMeta }>
>(() => resolvePayChannelConfigFields(detailData.value?.type, typeOptions.value));

/** 字典 code → 文本 */
function optionText(options: WebOption[], code?: string) {
  if (!code) {
    return '-';
  }
  return options.find((item) => item.code === code)?.name ?? code;
}

/** 状态 → 标签色 */
function statusColor(status?: PayChannelDTO['status']) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

/** 读取渠道参数值（布尔转是/否，空值统一 -） */
function configValue(
  field: PayChannelConfigField & { meta: PayChannelConfigFieldMeta },
) {
  const raw = detailData.value?.config?.[field.name];
  if (raw === undefined || raw === null || raw === '') {
    return '-';
  }
  if (field.meta.bool) {
    return raw === true ? '是' : '否';
  }
  return String(raw);
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      const [groups, types] = await Promise.all([
        getPayChannelWebOptions(),
        getPayChannelTypeOptions(),
      ]);
      typeOptions.value = types;
      sceneOptions.value = groups.scenes ?? [];
      statusOptions.value = groups.statuses ?? [];
      featureOptions.value = groups.features ?? [];
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      detailData.value = await getPayChannelDetailApi(id);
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
            <div class="text-xs text-muted-foreground">渠道名称</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.name || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">渠道编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">渠道类型</div>
            <div class="mt-1 break-all text-sm">
              {{ optionText(typeOptions, detailData.type) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">支付场景</div>
            <div class="mt-1 break-all text-sm">
              {{ optionText(sceneOptions, detailData.scene) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">绑定终端</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.terminalNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">优先级</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.priority ?? 0 }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">特性</div>
            <div class="mt-1 flex flex-wrap items-center gap-1">
              <Tag
                v-for="feature in detailData.features ?? []"
                :key="feature"
                color="processing"
              >
                {{ optionText(featureOptions, feature) }}
              </Tag>
              <span v-if="!detailData.features?.length" class="text-sm">-</span>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">渠道说明</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.description || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属组织</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.orgName || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 渠道参数 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">渠道参数</span>
        </div>
        <div v-if="configFields.length" class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div
            v-for="field in configFields"
            :key="field.name"
            :class="{ 'col-span-2': field.meta.textarea }"
          >
            <div class="text-xs text-muted-foreground">
              {{ field.meta.label }}
            </div>
            <div
              class="mt-1 break-all text-sm"
              :class="{ 'whitespace-pre-wrap': field.meta.textarea }"
            >
              {{ configValue(field) }}
            </div>
          </div>
        </div>
        <div v-else class="text-sm text-muted-foreground">-</div>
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
