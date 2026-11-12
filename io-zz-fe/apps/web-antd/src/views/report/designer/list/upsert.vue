<script setup lang="ts">
/**
 * 列表报表设计器（与「大屏设计器」完全独立）
 * @description 列表报表只维护「引用哪个数据集 + 基础信息」：
 * 列字段、显示名、查询口径都在数据集里统一维护，因此同一份口径
 * 可同时给列表报表与多个大屏图表复用。
 */
import { computed, ref, watch } from 'vue';

import {
  Button,
  Col,
  Form,
  Input,
  InputNumber,
  Row,
  Select,
  Spin,
  Switch,
  Table,
  TreeSelect,
} from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  type ReportColumnCondition,
  type ReportColumnFixed,
  type ReportColumnSummary,
  type ReportListColumnConfig,
} from '#/api';

import { useReportForm } from '../report-form';
import ColumnFormatModal from './column-format-modal.vue';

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
  listConfig,
  loading,
  saving,
  selectedDataset,
  submit: persist,
} = useReportForm('LIST');

/** 列固定位置下拉 */
const FIXED_OPTIONS: { label: string; value: ReportColumnFixed }[] = [
  { label: '左冻结', value: 'left' },
  { label: '右冻结', value: 'right' },
];

/** 列合计方式下拉 */
const SUMMARY_OPTIONS: { label: string; value: ReportColumnSummary }[] = [
  { label: '不参与', value: 'none' },
  { label: '求和', value: 'sum' },
  { label: '平均值', value: 'avg' },
  { label: '计数', value: 'count' },
  { label: '最大值', value: 'max' },
  { label: '最小值', value: 'min' },
];

/** 列配置表格列（收紧列宽，保证在抽屉内完整显示、无需横向滚动） */
const columnSettingColumns = [
  { title: '字段', dataIndex: 'field', key: 'field', width: 150, ellipsis: true },
  { title: '显示名', key: 'label', width: 120 },
  { title: '列宽', key: 'width', width: 80 },
  { title: '排序', key: 'sortable', width: 52, align: 'center' },
  { title: '筛选', key: 'filterable', width: 52, align: 'center' },
  { title: '冻结', key: 'fixed', width: 92 },
  { title: '合计', key: 'summary', width: 96 },
  { title: '条件格式', key: 'conditions', width: 84, align: 'center' },
];

/** 分组小计字段下拉（数据集输出列） */
const groupByOptions = computed(() =>
  listConfig.columns.map((c) => ({ label: c.label || c.field, value: c.field })),
);

/** 条件格式编辑弹窗态 */
const formatOpen = ref(false);
const editingColumn = ref<ReportListColumnConfig>();

function openFormat(col: ReportListColumnConfig) {
  editingColumn.value = col;
  formatOpen.value = true;
}

function onFormatUpdate(conds: ReportColumnCondition[]) {
  if (editingColumn.value) {
    editingColumn.value.conditions = conds;
  }
}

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
      <!-- 基础信息：栅格两列布局，一行多个输入项 -->
      <Row :gutter="16">
        <Col :span="12">
          <Form.Item label="数据集" required>
            <Select
              v-model:value="form.datasetId"
              option-filter-prop="label"
              placeholder="请选择数据集（带入名称与分类）"
              show-search
              :options="datasetOptions"
              @change="(value) => handleDatasetChange(value as number)"
            />
            <div
              v-if="selectedDataset"
              class="mt-1 text-xs text-muted-foreground"
            >
              编码 {{ selectedDataset.code }}
              <template v-if="selectedDataset.description">
                · {{ selectedDataset.description }}
              </template>
            </div>
          </Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item label="报表名称" required>
            <Input v-model:value="form.name" placeholder="报表名称" />
          </Form.Item>
        </Col>
      </Row>
      <Row :gutter="16">
        <Col :span="12">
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
        </Col>
        <Col :span="12">
          <Form.Item label="状态">
            <Select
              v-model:value="form.status"
              :field-names="{ label: 'name', value: 'code' }"
              :options="ENABLE_STATUS_OPTIONS"
            />
          </Form.Item>
        </Col>
      </Row>
      <Row :gutter="16">
        <Col :span="6">
          <Form.Item label="排序">
            <InputNumber v-model:value="form.priority" :min="0" class="w-full" />
          </Form.Item>
        </Col>
        <Col :span="18">
          <Form.Item label="说明">
            <Input v-model:value="form.description" placeholder="可选" />
          </Form.Item>
        </Col>
      </Row>
    </Form>

    <!-- 列配置：选择数据集后自动载入输出字段，可设排序/筛选/冻结/合计/条件格式 -->
    <div class="mt-2 rounded-md border border-muted">
      <div
        class="flex items-center justify-between border-b border-muted px-3 py-2"
      >
        <span class="text-sm font-medium">列配置</span>
        <span class="text-xs text-muted-foreground">
          选择数据集后自动载入输出字段
        </span>
      </div>
      <div class="p-2">
        <Table
          v-if="listConfig.columns.length"
          :columns="columnSettingColumns"
          :data-source="listConfig.columns"
          :pagination="false"
          :scroll="{ x: 760 }"
          bordered
          row-key="field"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'field'">
              <span class="font-mono text-xs">
                {{ (record as ReportListColumnConfig).field }}
              </span>
            </template>
            <template v-else-if="column.key === 'label'">
              <Input
                v-model:value="(record as ReportListColumnConfig).label"
                size="small"
              />
            </template>
            <template v-else-if="column.key === 'width'">
              <InputNumber
                v-model:value="(record as ReportListColumnConfig).width"
                :min="40"
                class="w-full"
                size="small"
              />
            </template>
            <template v-else-if="column.key === 'sortable'">
              <Switch
                v-model:checked="(record as ReportListColumnConfig).sortable"
                size="small"
              />
            </template>
            <template v-else-if="column.key === 'filterable'">
              <Switch
                v-model:checked="(record as ReportListColumnConfig).filterable"
                size="small"
              />
            </template>
            <template v-else-if="column.key === 'fixed'">
              <Select
                v-model:value="(record as ReportListColumnConfig).fixed"
                :options="FIXED_OPTIONS"
                allow-clear
                :dropdown-match-select-width="false"
                class="w-full"
                placeholder="不冻结"
                size="small"
              />
            </template>
            <template v-else-if="column.key === 'summary'">
              <Select
                v-model:value="(record as ReportListColumnConfig).summary"
                :options="SUMMARY_OPTIONS"
                allow-clear
                :dropdown-match-select-width="false"
                class="w-full"
                placeholder="不参与"
                size="small"
              />
            </template>
            <template v-else-if="column.key === 'conditions'">
              <Button
                size="small"
                @click="openFormat(record as ReportListColumnConfig)"
              >
                {{
                  (record as ReportListColumnConfig).conditions?.length
                    ? `${(record as ReportListColumnConfig).conditions!.length} 条`
                    : '设置'
                }}
              </Button>
            </template>
          </template>
        </Table>
        <div
          v-else
          class="py-6 text-center text-xs text-muted-foreground"
        >
          请先选择数据集以载入输出字段
        </div>
      </div>
    </div>

    <!-- 分组小计 + 分页 -->
    <div
      class="mt-2 flex flex-wrap items-end gap-4 rounded-md border border-muted p-3"
    >
      <div class="flex flex-col gap-1">
        <span class="text-xs text-muted-foreground">分组小计字段</span>
        <Select
          v-model:value="listConfig.groupByField"
          :options="groupByOptions"
          allow-clear
          class="w-48"
          option-filter-prop="label"
          placeholder="不分组"
          show-search
        />
      </div>
      <div class="flex flex-col gap-1">
        <span class="text-xs text-muted-foreground">每页条数</span>
        <InputNumber
          v-model:value="listConfig.pageSize"
          :max="200"
          :min="10"
          class="w-24"
        />
      </div>
      <span class="max-w-md text-xs leading-relaxed text-muted-foreground">
        分组小计：按所选维度列分组并在各组后插入小计行；合计列在总计行与各组小计行生效。
      </span>
    </div>

    <div
      class="mt-2 rounded-md border border-muted bg-muted/40 p-3 text-xs leading-relaxed text-muted-foreground"
    >
      列表报表直接复用数据集的输出字段与显示名；查询条件、过滤、排序在数据集里维护，
      因此同一份口径可同时用于列表与多个大屏图表。列展示增强（排序/筛选/冻结/合计/条件格式）在此处配置。
    </div>
  </Spin>

  <ColumnFormatModal
    v-model:open="formatOpen"
    :conditions="editingColumn?.conditions"
    :title="`条件格式：${editingColumn?.label || editingColumn?.field || ''}`"
    @update:conditions="onFormatUpdate"
  />
</template>
