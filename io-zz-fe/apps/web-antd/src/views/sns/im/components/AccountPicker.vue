<script setup lang="ts">
import type { ImAccountOption } from '#/api';

import { computed, ref } from 'vue';

import { Select } from 'ant-design-vue';

const props = withDefaults(
  defineProps<{
    excludeIds?: number[];
    modelValue?: number[];
    multiple?: boolean;
    options?: ImAccountOption[];
    placeholder?: string;
  }>(),
  {
    excludeIds: () => [],
    modelValue: () => [],
    multiple: true,
    options: () => [],
    placeholder: '搜索姓名 / 账号 / 账号ID',
  },
);

const emit = defineEmits<{
  'update:modelValue': [value: number[]];
}>();

const keyword = ref('');

const selectOptions = computed(() => {
  const value = keyword.value.trim().toLowerCase();
  const excluded = new Set(props.excludeIds.map(Number));
  return props.options
    .filter((item) => {
      if (!item.id || excluded.has(item.id)) {
        return false;
      }
      return (
        !value ||
        [item.nickName, item.accountName, String(item.id)].some((field) =>
          field?.toLowerCase().includes(value),
        )
      );
    })
    .map((item) => ({
      label: `${item.nickName || item.accountName || item.id}（${item.accountName}）`,
      value: item.id,
    }));
});

const currentValue = computed(() =>
  props.multiple ? props.modelValue ?? [] : props.modelValue?.[0],
);

function handleChange(input: unknown) {
  const ids = (Array.isArray(input) ? input : input == null ? [] : [input])
    .map((item) => Number(item))
    .filter((id) => Number.isFinite(id) && id > 0);
  emit('update:modelValue', props.multiple ? ids : ids.slice(-1));
}

</script>

<template>
  <Select
    :allow-clear="true"
    :filter-option="false"
    :mode="multiple ? 'multiple' : undefined"
    :options="selectOptions"
    :placeholder="placeholder"
    :value="currentValue"
    class="w-full"
    show-search
    @change="handleChange"
    @search="keyword = $event"
  >
    <template #notFoundContent>
      <span class="text-xs text-text-tertiary">未找到匹配账号</span>
    </template>
  </Select>
</template>
