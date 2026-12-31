<script setup lang="ts">
/**
 * 列表列条件格式编辑器（阈值着色）
 * @description 编辑单条列的 conditions 规则数组：按顺序命中第一条即生效。
 * value 在编辑态统一按字符串处理，IN/NOT_IN、BETWEEN 用逗号分隔（如 1,2,3 / 10,20）；
 * 查看器比较时再做解析，因此无需在前端区分数组/字符串。
 * 每条规则为一张卡片：条件（操作符 + 比较值）与样式（字色/底色调色盘 + 替换文本），
 * 各控件带文本说明；内容区限高滚动，底部「确定/取消」始终可见。
 */
import type { ReportColumnCondition, ReportConditionOp } from '#/api';

import { ref, watch } from 'vue';

import { Button, Input, Modal, Select } from 'ant-design-vue';

import ColorPicker from '../../../../components/color-picker/ColorPicker.vue';

interface EditCondition {
  op: ReportConditionOp;
  value: string;
  color?: string;
  background?: string;
  text?: string;
}

const props = defineProps<{
  open: boolean;
  conditions?: ReportColumnCondition[];
  title?: string;
}>();

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void;
  (e: 'update:conditions', value: ReportColumnCondition[]): void;
}>();

const OP_OPTIONS: { label: string; value: ReportConditionOp }[] = [
  { label: '等于', value: 'EQ' },
  { label: '不等于', value: 'NE' },
  { label: '大于', value: 'GT' },
  { label: '大于等于', value: 'GE' },
  { label: '小于', value: 'LT' },
  { label: '小于等于', value: 'LE' },
  { label: '属于(逗号分隔)', value: 'IN' },
  { label: '不属于(逗号分隔)', value: 'NOT_IN' },
  { label: '区间(起始,结束)', value: 'BETWEEN' },
];

const draft = ref<EditCondition[]>([]);

watch(
  () => props.open,
  (open) => {
    if (open) {
      draft.value = (props.conditions ?? []).map((c) => ({
        background: c.background,
        color: c.color,
        op: c.op,
        text: c.text,
        value: c.value == null ? '' : String(c.value),
      }));
    }
  },
);

function addRule() {
  draft.value.push({
    background: '',
    color: '',
    op: 'EQ',
    text: '',
    value: '',
  });
}

function removeRule(index: number) {
  draft.value.splice(index, 1);
}

function close() {
  emit('update:open', false);
}

function confirm() {
  const result: ReportColumnCondition[] = draft.value
    .filter((c) => c.op && c.value !== '')
    .map((c) => ({
      background: c.background || undefined,
      color: c.color || undefined,
      op: c.op,
      text: c.text || undefined,
      value: c.value,
    }));
  emit('update:conditions', result);
  emit('update:open', false);
}
</script>

<template>
  <Modal
    :open="open"
    :title="title || '条件格式'"
    width="680px"
    ok-text="确定"
    cancel-text="取消"
    :body-style="{ maxHeight: '56vh', overflowY: 'auto' }"
    @cancel="close"
    @ok="confirm"
  >
    <div class="flex flex-col gap-3">
      <div
        v-for="(rule, index) in draft"
        :key="index"
        class="flex flex-col gap-2 rounded-md border border-muted p-3"
      >
        <!-- 条件：操作符 + 比较值 -->
        <div class="flex items-center gap-2">
          <span class="w-12 shrink-0 text-xs text-muted-foreground">条件</span>
          <Select
            v-model:value="rule.op"
            :options="OP_OPTIONS"
            class="w-40"
            size="small"
          />
          <Input
            v-model:value="rule.value"
            class="min-w-0 flex-1"
            placeholder="比较值；属于/不属于用逗号分隔（如 1,2,3），区间填 起始,结束（如 10,20）"
            size="small"
          />
          <Button
            danger
            size="small"
            type="link"
            @click="removeRule(index)"
          >
            删除规则
          </Button>
        </div>
        <!-- 样式：字色 / 底色（调色盘）+ 替换文本 -->
        <div class="flex flex-wrap items-center gap-x-6 gap-y-2">
          <span class="flex items-center gap-1.5">
            <span class="text-xs text-muted-foreground">字色</span>
            <ColorPicker v-model:value="rule.color" size="small" />
          </span>
          <span class="flex items-center gap-1.5">
            <span class="text-xs text-muted-foreground">底色</span>
            <ColorPicker v-model:value="rule.background" size="small" />
          </span>
          <span class="flex min-w-56 flex-1 items-center gap-1.5">
            <span class="shrink-0 text-xs text-muted-foreground">替换文本</span>
            <Input
              v-model:value="rule.text"
              placeholder="可选；命中后替代原值显示"
              size="small"
            />
          </span>
        </div>
      </div>

      <Button block type="dashed" @click="addRule">+ 新增规则</Button>

      <div class="text-xs leading-relaxed text-muted-foreground">
        规则按顺序生效，命中第一条即停止；「字色/底色」留空表示不设置，点击色块打开调色盘选取，
        也可在触发器上直接看到十六进制值；勾选「清空」可移除该项颜色。
      </div>
    </div>
  </Modal>
</template>
