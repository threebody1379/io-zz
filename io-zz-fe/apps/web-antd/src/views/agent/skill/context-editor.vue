<script setup lang="ts">
import type { SkillContextItem } from '#/api';

import { Button, Checkbox, Input } from 'ant-design-vue';

const props = defineProps<{
  /** 上下文参数列表（v-model） */
  modelValue: SkillContextItem[];
}>();

const emit = defineEmits<{
  'update:modelValue': [SkillContextItem[]];
}>();

/** 新增一条空上下文参数 */
function addItem() {
  emit('update:modelValue', [
    ...props.modelValue,
    { key: '', description: '', required: false, value: '' },
  ]);
}

/** 删除指定下标的上下文参数 */
function removeItem(index: number) {
  const next = [...props.modelValue];
  next.splice(index, 1);
  emit('update:modelValue', next);
}

/** 修改指定下标的某个字段（不可变更新，避免直接改动 prop） */
function updateField(index: number, field: keyof SkillContextItem, value: any) {
  emit(
    'update:modelValue',
    props.modelValue.map((item, i) => (i === index ? { ...item, [field]: value } : item)),
  );
}
</script>

<template>
  <div class="flex flex-col gap-2">
    <div v-for="(item, index) in modelValue" :key="index" class="rounded-md border border-border p-3">
      <div class="mb-2 flex items-center gap-2">
        <Input
          class="flex-1"
          placeholder="参数名（key）"
          :value="item.key"
          @update:value="(value: string) => updateField(index, 'key', value)"
        />
        <Checkbox
          :checked="item.required"
          @change="(e: any) => updateField(index, 'required', e.target.checked)"
        >
          必填
        </Checkbox>
        <Button danger size="small" type="link" @click="removeItem(index)">删除</Button>
      </div>
      <Input
        class="mb-2"
        placeholder="参数说明"
        :value="item.description"
        @update:value="(value: string) => updateField(index, 'description', value)"
      />
      <Input
        placeholder="参数值"
        :value="item.value"
        @update:value="(value: string) => updateField(index, 'value', value)"
      />
    </div>
    <Button block type="dashed" @click="addItem">添加上下文参数</Button>
    <div v-if="modelValue.length === 0" class="text-xs text-muted-foreground">
      可留空；留空表示该技能无上下文参数
    </div>
  </div>
</template>
