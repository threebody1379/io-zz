<script setup lang="ts">
/**
 * 列表报表设计器（与「大屏设计器」完全独立）
 * @description 列表报表只维护「引用哪个数据集 + 基础信息」：
 * 列字段、显示名、查询口径都在数据集里统一维护，因此同一份口径
 * 可同时给列表报表与多个大屏图表复用。
 */
import { watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import { ENABLE_STATUS_OPTIONS } from '#/api';

import { useReportForm } from '../report-form';

const props = defineProps<{
  /** 编辑时的报表 ID，不传表示新增 */
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const {
  categoryTreeOptions,
  datasetOptions,
  form,
  handleDatasetChange,
  init,
  loading,
  saving,
  selectedDataset,
  submit: persist,
} = useReportForm('LIST');

async function submit() {
  if (await persist()) {
    emit('success');
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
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
  <Spin :spinning="loading">
    <Form class="flex flex-col gap-1" layout="vertical">
      <Form.Item label="数据集" required>
        <Select
          v-model:value="form.datasetId"
          option-filter-prop="label"
          placeholder="请选择数据集（带入名称与分类）"
          show-search
          :options="datasetOptions"
          @change="(value) => handleDatasetChange(value as number)"
        />
        <div v-if="selectedDataset" class="mt-1 text-xs text-muted-foreground">
          编码 {{ selectedDataset.code }}
          <template v-if="selectedDataset.description">
            · {{ selectedDataset.description }}
          </template>
        </div>
      </Form.Item>

      <Form.Item label="报表名称" required>
        <Input v-model:value="form.name" placeholder="报表名称" />
      </Form.Item>

      <Form.Item label="分类" required>
        <TreeSelect
          v-model:value="form.categoryId"
          placeholder="请选择分类"
          :dropdown-style="{
            minWidth: '220px',
            maxHeight: '320px',
            overflow: 'auto',
          }"
          :tree-data="categoryTreeOptions"
          tree-default-expand-all
        />
      </Form.Item>

      <Form.Item label="状态">
        <Select
          v-model:value="form.status"
          :field-names="{ label: 'name', value: 'code' }"
          :options="ENABLE_STATUS_OPTIONS"
        />
      </Form.Item>

      <Form.Item label="排序">
        <InputNumber v-model:value="form.priority" :min="0" class="w-full" />
      </Form.Item>

      <Form.Item label="说明">
        <Input v-model:value="form.description" placeholder="可选" />
      </Form.Item>
    </Form>

    <div class="rounded-md border border-muted bg-muted/40 p-3 text-xs leading-relaxed text-muted-foreground">
      列表报表直接复用数据集的输出字段与显示名；查询条件、过滤、排序在数据集里维护，
      因此同一份口径可同时用于列表与多个大屏图表。
    </div>
  </Spin>
</template>
