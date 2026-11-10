<script setup lang="ts">
/**
 * 大屏报表设计页（与「列表设计器」完全独立）
 * @description
 * - 整页深色画布，报表基础信息收纳在顶部工具条，把可视区域尽量留给画布；
 * - 数据不再依赖报表级「一个数据集」，画布中每个组件各自绑定数据集，
 *   因此一张大屏可以同时引用多个数据集、放多个明细表。
 */
import { ref, watch } from 'vue';

import { IconifyIcon } from '@vben/icons';

import {
  Button,
  Input,
  InputNumber,
  Select,
  TreeSelect,
} from 'ant-design-vue';

import { ENABLE_STATUS_OPTIONS } from '#/api';

import { useReportForm } from '../report-form';
import ScreenDesigner from './screen-designer.vue';

const props = defineProps<{
  /** 编辑时的报表 ID，不传表示新增 */
  id?: number;
}>();

const emit = defineEmits<{
  /** 取消（由父级关闭大屏编辑页） */
  cancel: [];
  /** 保存成功 */
  success: [];
}>();

const {
  categoryTreeOptions,
  dataSources,
  datasets,
  form,
  init,
  loading,
  saving,
  screenInitial,
  submit: persist,
} = useReportForm('SCREEN');

const studioRef = ref<InstanceType<typeof ScreenDesigner>>();

async function submit() {
  const config = studioRef.value?.buildConfig();
  if (!config) {
    return;
  }
  if (await persist(config)) {
    emit('success');
  }
}

/** 暴露给父级：抽屉/弹窗底栏可直接调用 */
defineExpose({ saving, submit });

watch(
  () => props.id,
  async (id) => {
    await init(id);
  },
  { immediate: true },
);
</script>

<template>
  <div class="screen-report flex h-full min-h-0 flex-col bg-[#070d18]">
    <!-- 顶部工具条：报表基础信息 -->
    <header
      class="screen-head flex flex-wrap items-center gap-x-3 gap-y-2 border-b border-[#16263d] bg-gradient-to-r from-[#0b1a2e] via-[#0a1526] to-[#0b1a2e] px-4 py-2"
    >
      <div class="flex items-center gap-2">
        <span
          class="flex size-8 items-center justify-center rounded-lg bg-gradient-to-br from-[#2563eb] to-[#0ea5e9] shadow-[0_0_16px_rgba(37,99,235,0.45)]"
        >
          <IconifyIcon class="size-4 text-white" icon="lucide:monitor-play" />
        </span>
        <div class="flex flex-col leading-tight">
          <span class="text-sm font-semibold tracking-wide text-[#dbeafe]">
            大屏设计
          </span>
          <span class="text-[11px] text-[#5f7695]">
            {{ form.code || '保存后自动生成编码' }}
          </span>
        </div>
      </div>

      <span class="mx-1 h-8 w-px bg-[#1b2c45]"></span>

      <label class="flex items-center gap-1.5">
        <span class="text-[11px] whitespace-nowrap text-[#7d94b5]">
          报表名称
        </span>
        <Input
          v-model:value="form.name"
          class="w-44"
          placeholder="必填"
          size="small"
        />
      </label>

      <label class="flex items-center gap-1.5">
        <span class="text-[11px] whitespace-nowrap text-[#7d94b5]">分类</span>
        <TreeSelect
          v-model:value="form.categoryId"
          class="w-40"
          placeholder="必选"
          size="small"
          :dropdown-style="{ maxHeight: '320px', minWidth: '220px' }"
          :tree-data="categoryTreeOptions"
          tree-default-expand-all
        />
      </label>

      <label class="flex items-center gap-1.5">
        <span class="text-[11px] whitespace-nowrap text-[#7d94b5]">状态</span>
        <Select
          v-model:value="form.status"
          class="w-24"
          size="small"
          :field-names="{ label: 'name', value: 'code' }"
          :options="ENABLE_STATUS_OPTIONS"
        />
      </label>

      <label class="flex items-center gap-1.5">
        <span class="text-[11px] whitespace-nowrap text-[#7d94b5]">排序</span>
        <InputNumber
          v-model:value="form.priority"
          class="w-20"
          :min="0"
          size="small"
        />
      </label>

      <label class="flex min-w-[160px] flex-1 items-center gap-1.5">
        <span class="text-[11px] whitespace-nowrap text-[#7d94b5]">说明</span>
        <Input
          v-model:value="form.description"
          class="flex-1"
          placeholder="可选"
          size="small"
        />
      </label>

      <div class="ml-auto flex items-center gap-2">
        <Button size="small" @click="emit('cancel')">取消</Button>
        <Button :loading="saving" size="small" type="primary" @click="submit">
          保存
        </Button>
      </div>
    </header>

    <!-- 设计区 -->
    <div class="flex min-h-0 flex-1">
      <div
        v-if="loading"
        class="flex flex-1 items-center justify-center gap-2 text-xs text-[#5f7695]"
      >
        <IconifyIcon class="size-4 animate-spin" icon="lucide:loader-circle" />
        正在加载画布配置…
      </div>
      <ScreenDesigner
        v-else
        ref="studioRef"
        class="min-h-0 flex-1"
        :data-sources="dataSources"
        :datasets="datasets"
        :initial-config="screenInitial"
      />
    </div>
  </div>
</template>

<style scoped>
/* 工具条与属性面板统一深色输入框，避免浅色控件在深色画布上突兀 */
.screen-head :deep(.ant-input),
.screen-head :deep(.ant-input-number),
.screen-head :deep(.ant-select-selector),
.screen-head :deep(.ant-select-selector .ant-select-selection-search-input) {
  border-color: #1e3350 !important;
  background-color: #0f1d31 !important;
  color: #cfe3ff !important;
}

.screen-head :deep(.ant-input::placeholder),
.screen-head :deep(.ant-select-selection-placeholder),
.screen-head :deep(.ant-select-arrow),
.screen-head :deep(.ant-input-number-input) {
  color: #7d94b5 !important;
}

.screen-head :deep(.ant-select-selection-item) {
  color: #cfe3ff !important;
}

.screen-head :deep(.ant-input:hover),
.screen-head :deep(.ant-select:hover .ant-select-selector),
.screen-head :deep(.ant-input:focus),
.screen-head :deep(.ant-select-focused .ant-select-selector) {
  border-color: #2f6fb8 !important;
  box-shadow: none !important;
}
</style>
