<script setup lang="ts">
import type { AttrDTO, AttrType, AttrValueType, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getAttrDetailApi,
  getAttrTypeOptions,
  getAttrValueTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = withDefaults(
  defineProps<{
    id?: number;
    attrType?: AttrType;
  }>(),
  { attrType: 'MATERIAL' },
);

const detailData = ref<AttrDTO | null>(null);
const loading = ref(false);
const domainOptions = ref<WebOption[]>([]);
const valueTypeOptions = ref<WebOption[]>([]);

/** 属性域 / 录入方式 → 文本 */
function domainText(type?: AttrType) {
  return domainOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function valueTypeText(valueType?: AttrValueType) {
  return valueTypeOptions.value.find((item) => item.code === valueType)?.name ?? valueType ?? '-';
}

/** 状态 → 文本 */
function statusText(status?: string) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return status || '-';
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
      detailData.value = await getAttrDetailApi(id, { type: props.attrType });
    } catch {
      detailData.value = null;
      message.error('属性详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getAttrTypeOptions().then((options) => {
  domainOptions.value = options;
});
getAttrValueTypeOptions().then((options) => {
  valueTypeOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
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
          <div class="text-xs text-muted-foreground">属性域</div>
          <div class="mt-1 break-all text-sm">{{ domainText(detailData.type) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">录入方式</div>
          <div class="mt-1 break-all text-sm">
            {{ valueTypeText(detailData.valueType) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">属性必填</div>
          <div class="mt-1">
            <Tag :color="detailData.isRequired ? 'orange' : 'default'">
              {{ detailData.isRequired ? '必填' : '非必填' }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">排序</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.priority ?? 0 }}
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

    <div
      v-if="detailData"
      class="my-5 border-t border-dashed border-border"
    ></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">候选项</span>
      </div>
      <div v-if="detailData.options?.length" class="flex flex-wrap gap-2">
        <Tag v-for="item in detailData.options" :key="item.value" color="blue">
          {{ item.label || item.value }}
        </Tag>
      </div>
      <div v-else class="text-sm text-muted-foreground">
        无候选项（仅单选 / 多选录入方式需要配置）
      </div>
    </section>

    <div
      v-if="detailData"
      class="my-5 border-t border-dashed border-border"
    ></div>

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
  </Spin>
</template>
